package com.gtl.enhancedcore.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageHelper;
import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.objects.Object2LongMap;

import java.util.ArrayList;
import java.util.Map;

/** Keep upstream insert/backoff limits without restarting at the same failed keys. */
public final class AeFairRefunds {
    private static final int BUDGET = 64;
    // Foreign maps have no stable slot cursor. Retain only unvisited keys, never
    // quantities or a live iterator. Weak identity keys cannot retain the machine.
    private static final Map<Object2LongMap<?>, Sweep> SWEEPS = new MapMaker().weakKeys().makeMap();

    private AeFairRefunds() {}

    public static <T extends AEKey> boolean refund(Object2LongMap<T> buffer, IGrid grid, IActionSource source) {
        if ((Object2LongMap<?>) buffer instanceof PendingLongOutputs pending) {
            return pending.flush(grid, source, BUDGET);
        }
        Sweep sweep = SWEEPS.get(buffer);
        if (sweep != null && sweep.active || PendingWindow.active(buffer)) return false;
        if (buffer.isEmpty()) {
            if (sweep != null) SWEEPS.remove(buffer);
            return false;
        }
        if (grid == null) return false;
        // Five keys or fewer always fit, even on total rejection. No saved sweep
        // or per-call list is needed, and callbacks still cannot invalidate an iterator.
        PendingWindow small = null;
        if (buffer.size() <= PendingWindow.FAILURE_LIMIT) {
            if (sweep != null) SWEEPS.remove(buffer);
            small = PendingWindow.small(buffer);
        } else {
            if (sweep == null) {
                sweep = new Sweep();
                SWEEPS.put(buffer, sweep);
            }
            sweep.active = true;
        }
        try {
            if (small == null && sweep.next == sweep.remaining.size()) {
                sweep.remaining.clear();
                sweep.next = 0;
                sweep.remaining.ensureCapacity(buffer.size());
                for (T key : buffer.keySet()) sweep.remaining.add(key);
            }
            var storage = grid.getStorageService().getInventory();
            var energy = grid.getEnergyService();
            boolean inserted = false;
            int failures = 0;
            int budget = small == null ? Math.min(BUDGET, sweep.remaining.size() - sweep.next) : buffer.size();
            while (budget-- > 0 && failures < PendingWindow.FAILURE_LIMIT) {
                @SuppressWarnings("unchecked") T key = (T) (small != null ? small.nextKey()
                        : sweep.remaining.set(sweep.next++, null));
                long amount = buffer.getOrDefault(key, 0L);
                if (amount <= 0) {
                    buffer.removeLong(key);
                    continue;
                }
                long moved = StorageHelper.poweredInsert(energy, storage, key, amount, source);
                if (moved > 0) {
                    long current = buffer.getOrDefault(key, 0L);
                    if (current == moved) buffer.removeLong(key);
                    else if (current > moved) buffer.put(key, current - moved);
                    inserted = true;
                    failures = 0;
                } else {
                    failures++;
                }
            }
            return inserted;
        } finally {
            if (small != null) {
                small.finish();
            } else {
                sweep.active = false;
                if (buffer.isEmpty() || sweep.remaining.size() > BUDGET && sweep.next == sweep.remaining.size()) {
                    SWEEPS.remove(buffer);
                }
            }
        }
    }

    private static final class Sweep {
        private final ArrayList<AEKey> remaining = new ArrayList<>();
        private int next;
        private boolean active;
    }
}

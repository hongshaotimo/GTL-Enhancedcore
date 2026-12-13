package com.gtl.enhancedcore.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;

import java.util.ArrayList;
import java.util.Map;

/** Keep upstream insert/backoff limits without restarting at the same failed keys. */
public final class AeFairRefunds {
    private static final int BUDGET = 64;
    private static final int FAILURE_LIMIT = 5;
    // A live iterator can't survive mutations between ticks. Only retain unvisited keys;
    // the weak identity key neither rehashes the inventory nor keeps its owner alive.
    private static final Map<Object2LongMap<?>, Sweep> SWEEPS = new MapMaker().weakKeys().makeMap();

    private AeFairRefunds() {}

    public static <T extends AEKey> boolean refund(Object2LongMap<T> buffer, IGrid grid, IActionSource source) {
        if (buffer.isEmpty()) {
            SWEEPS.remove(buffer);
            return false;
        }
        if (grid == null) return false;
        MEStorage storage = grid.getStorageService().getInventory();
        IEnergyService energy = grid.getEnergyService();
        AeExactOutputBuffer exact = (Object2LongMap<?>)buffer instanceof AeExactOutputBuffer wide ? wide : null;
        Sweep sweep = SWEEPS.get(buffer);
        int failures = 0;
        boolean inserted = false;
        if (sweep == null) {
            var iterator = Object2LongMaps.fastIterator(buffer);
            for (int visited = 0; visited < BUDGET && failures < FAILURE_LIMIT && iterator.hasNext(); visited++) {
                var entry = iterator.next();
                T key = entry.getKey();
                long amount = entry.getLongValue();
                long moved = amount > 0 ? StorageHelper.poweredInsert(energy, storage, key, amount, source) : 0;
                if (amount <= 0 || moved >= amount && (exact == null || exact.wideAmount(key) == null)) {
                    iterator.remove();
                    if (exact != null) exact.forgetWideAmount(key);
                } else if (moved > 0) {
                    if (exact != null) exact.addAmount(key, -moved);
                    else entry.setValue(amount - moved);
                }
                if (moved > 0) {
                    inserted = true;
                    failures = 0;
                } else if (amount > 0) {
                    failures++;
                }
            }
            if (iterator.hasNext()) {
                var remaining = new ArrayList<AEKey>();
                while (iterator.hasNext()) remaining.add(iterator.next().getKey());
                SWEEPS.put(buffer, new Sweep(remaining));
            }
            return inserted;
        }

        int end = sweep.next + Math.min(BUDGET, sweep.remaining.size() - sweep.next);
        while (sweep.next < end && failures < FAILURE_LIMIT) {
            @SuppressWarnings("unchecked") T key = (T) sweep.remaining.set(sweep.next, null);
            sweep.next++;
            long amount = buffer.getOrDefault(key, 0L);
            if (amount <= 0) {
                buffer.removeLong(key);
                if (exact != null) exact.forgetWideAmount(key);
                continue;
            }
            long moved = StorageHelper.poweredInsert(energy, storage, key, amount, source);
            if (moved > 0) {
                if (exact != null) exact.addAmount(key, -moved);
                else if (moved >= amount) buffer.removeLong(key);
                else buffer.put(key, amount - moved);
                inserted = true;
                failures = 0;
            } else {
                failures++;
            }
        }
        if (sweep.next == sweep.remaining.size() || buffer.isEmpty()) SWEEPS.remove(buffer);
        return inserted;
    }

    private static final class Sweep {
        private final ArrayList<AEKey> remaining;
        private int next;

        private Sweep(ArrayList<AEKey> remaining) { this.remaining = remaining; }
    }
}

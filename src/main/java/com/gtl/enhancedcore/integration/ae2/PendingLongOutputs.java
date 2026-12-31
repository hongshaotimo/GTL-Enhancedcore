package com.gtl.enhancedcore.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageHelper;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;

/** Core's live long output table. Only a slot position survives between refund calls. */
public class PendingLongOutputs extends Object2LongOpenHashMap<AEKey> {
    private transient int cursor;
    private transient PendingWindow active;
    private final transient PendingArrivals arrivals = new PendingArrivals();

    @Override
    public long put(AEKey what, long amount) {
        if (amount > 0 && active == null) arrivals.added(what);
        return super.put(what, amount);
    }

    @Override
    public long addTo(AEKey what, long delta) {
        if (delta > 0) arrivals.added(what);
        return super.addTo(what, delta);
    }

    @Override
    public void clear() {
        if (active != null) active.cleared = true;
        cursor = 0;
        arrivals.clear();
        super.clear();
        if (n > 1024) trim(16);
    }

    final boolean flush(IGrid grid, IActionSource source, int limit) {
        if (isEmpty() || grid == null || active != null) return false;
        AEKey preferred = arrivals.take();
        if (preferred != null && !containsKey(preferred)) preferred = null;
        int allowance = arrivals.allowance(grid, limit);
        int successes = 0;
        int scan = Math.min(limit, allowance * PendingWindow.FAILURE_LIMIT);
        PendingWindow window = active = PendingWindow.select(key, n, size, cursor, scan, preferred);
        try {
            var storage = grid.getStorageService().getInventory();
            var energy = grid.getEnergyService();
            int failures = 0;
            AEKey what;
            while (successes < allowance && failures < PendingWindow.FAILURE_LIMIT
                    && (what = window.nextKey()) != null) {
                long amount = getOrDefault(what, 0L);
                if (amount <= 0) {
                    removeLong(what);
                    continue;
                }
                long paid = StorageHelper.poweredInsert(energy, storage, what, amount, source);
                if (paid > 0) {
                    if (!window.cleared) debit(what, paid);
                    successes++;
                    failures = 0;
                } else {
                    if (++failures == PendingWindow.FAILURE_LIMIT) arrivals.stalled(what, size);
                }
            }
            return successes > 0;
        } finally {
            if (!window.cleared) arrivals.delivered(grid, successes);
            cursor = window.finish();
            active = null;
            if (isEmpty()) {
                cursor = 0;
                arrivals.clear();
            }
        }
    }

    // Storage may have queued more of the same key before returning.
    void debit(AEKey what, long paid) {
        long current = getOrDefault(what, 0L);
        if (current == paid) removeLong(what);
        else if (current > paid) put(what, current - paid);
    }
}

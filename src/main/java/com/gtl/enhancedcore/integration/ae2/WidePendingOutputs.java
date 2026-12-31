package com.gtl.enhancedcore.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageHelper;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

/** ADD's normal pending map with an ephemeral position, never a snapshot of unpaid quantities. */
public final class WidePendingOutputs extends Object2ObjectOpenHashMap<AEKey, Int128> {
    private transient int cursor;
    private transient boolean blocked;
    private transient PendingWindow active;
    private final transient PendingArrivals arrivals = new PendingArrivals();

    @Override
    public Int128 put(AEKey what, Int128 amount) {
        arrivals.added(what);
        return super.put(what, amount);
    }

    public boolean blocked() {
        return blocked && !isEmpty();
    }

    @Override
    public void clear() {
        if (active != null) active.cleared = true;
        arrivals.clear();
        super.clear();
        cursor = 0;
        blocked = false;
        if (n > 1024) trim(16);
    }

    public boolean flush(IGrid grid, IActionSource source, int limit) {
        if (isEmpty() || grid == null || active != null || limit <= 0) return false;
        limit = Math.min(limit, 4096);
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
            int attempts = 0;
            AEKey what;
            while (attempts < limit && successes < allowance && failures < PendingWindow.FAILURE_LIMIT
                    && (what = window.nextKey()) != null) {
                Int128 stock = get(what);
                if (stock == null) continue;
                if (!stock.isPositive()) {
                    remove(what);
                    continue;
                }
                // Keep ADD's split transfers, bounded by the quantity present before
                // this key's first offer. A callback may replace or top up the live value.
                Int128 remaining = window.remaining.set(stock);
                while (remaining.isPositive() && attempts < limit && successes < allowance) {
                    long offer = Math.min(remaining.longValue(), stock.longValue());
                    long paid = StorageHelper.poweredInsert(energy, storage, what, offer, source);
                    attempts++;
                    if (paid <= 0) {
                        if (++failures == PendingWindow.FAILURE_LIMIT) arrivals.stalled(what, size);
                        break;
                    }
                    successes++;
                    failures = 0;
                    if (window.cleared) break;
                    stock = get(what);
                    if (stock == null || stock.longValue() < paid) break;
                    remaining.add(-paid);
                    stock.add(-paid);
                    if (!stock.isPositive()) {
                        remove(what);
                        break;
                    }
                }
            }
            if (attempts != 0 && !window.cleared) blocked = successes == 0 && !isEmpty();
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
}

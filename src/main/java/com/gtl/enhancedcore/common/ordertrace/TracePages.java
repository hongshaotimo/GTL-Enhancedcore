package com.gtl.enhancedcore.common.ordertrace;

import com.lowdragmc.lowdraglib.side.item.IItemTransfer;

/** Only affects construction of the selected source menu, on its owning thread. */
public final class TracePages {
    private TracePages() {}
    private record Page(IItemTransfer inventory, int slot, long expiry) {}
    private static final ThreadLocal<Page> NEXT = new ThreadLocal<>();
    public static void prepare(IItemTransfer inventory, int slot) {
        NEXT.set(new Page(inventory, slot, System.nanoTime() + 3_000_000_000L));
    }
    public static int take(IItemTransfer inventory) {
        var page = NEXT.get();
        if (page == null) return -1;
        if (System.nanoTime() > page.expiry) { clear(); return -1; }
        if (page.inventory != inventory) return -1;
        clear();
        return page.slot;
    }
    public static void clear() { NEXT.remove(); }
}

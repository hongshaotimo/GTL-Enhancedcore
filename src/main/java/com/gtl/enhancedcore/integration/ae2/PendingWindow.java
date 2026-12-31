package com.gtl.enhancedcore.integration.ae2;

import appeng.api.stacks.AEKey;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

import java.util.Arrays;

/**
 * Select distinct keys before calling into storage. Its callbacks may grow, shrink or
 * reorder the live table. Never keep a fastutil iterator or an amount between calls.
 */
final class PendingWindow {
    static final int FAILURE_LIMIT = 5;
    private static final ThreadLocal<PendingWindow> LOCAL = ThreadLocal.withInitial(PendingWindow::new);

    private AEKey[] keys = new AEKey[8];
    private int[] positions = new int[8];
    final Int128 remaining = new Int128(0);
    private int count;
    private int next;
    private int end;
    private boolean busy;
    private PendingWindow nested;
    private Object2LongMap<?> foreign;
    boolean cleared;

    // A storage callback may synchronously flush a different machine. Reuse a
    // separate window at each active depth and reject recursion on the same map.
    private static PendingWindow acquire() {
        PendingWindow window = LOCAL.get();
        while (window.busy) {
            if (window.nested == null) window.nested = new PendingWindow();
            window = window.nested;
        }
        window.busy = true;
        window.cleared = false;
        window.next = 0;
        window.count = 0;
        return window;
    }

    static boolean active(Object2LongMap<?> map) {
        for (PendingWindow w = LOCAL.get(); w != null && w.busy; w = w.nested) {
            if (w.foreign == map) return true;
        }
        return false;
    }

    static PendingWindow small(Object2LongMap<? extends AEKey> map) {
        PendingWindow window = acquire();
        window.foreign = map;
        for (AEKey key : map.keySet()) window.keys[window.count++] = key;
        return window;
    }

    static PendingWindow select(Object[] slots, int capacity, int size, int cursor, int limit, AEKey preferred) {
        PendingWindow window = acquire();
        int count = Math.min(size, limit);
        if (count > window.keys.length) {
            int length = Integer.highestOneBit(count - 1) << 1;
            window.keys = new AEKey[length];
            window.positions = new int[length];
        }
        // fastutil 8.5.9 stores non-null keys in [0, n). Walk backwards like its
        // iterator, at most one lap. Empty pages still advance the cursor.
        int mask = capacity - 1;
        int index = cursor & mask;
        if (size == 1 && slots[index] != null) {
            window.keys[0] = (AEKey) slots[index];
            window.count = 1;
        } else {
            int probes = Math.min(capacity, Math.max(256, limit * 16));
            while (probes-- > 0 && window.count < count) {
                index = (index - 1) & mask;
                var key = (AEKey) slots[index];
                if (key == null) continue;
                if (preferred != null && preferred.equals(key)) {
                    if (window.count > 0) continue; // Already offered in the second position.
                    preferred = null;
                }
                window.positions[window.count] = index;
                window.keys[window.count++] = key;
                if (window.count == 1 && preferred != null && count > 1) {
                    // Keep the cursor on the ordinary lane even if this offer exhausts the budget.
                    window.positions[window.count] = index;
                    window.keys[window.count++] = preferred;
                }
            }
        }
        window.end = index;
        return window;
    }

    AEKey nextKey() {
        return cleared || next == count ? null : keys[next++];
    }

    int finish() {
        // A failure streak or a large split transfer may have left keys untried.
        int cursor = cleared ? 0 : next > 0 && next < count ? positions[next - 1] : end;
        Arrays.fill(keys, 0, count, null);
        foreign = null;
        busy = false;
        return cursor;
    }
}

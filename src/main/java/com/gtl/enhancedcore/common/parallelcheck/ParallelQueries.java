package com.gtl.enhancedcore.common.parallelcheck;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;

/** A bounded FIFO of visible pages, independent of the number of installed controllers. */
final class ParallelQueries {
    private static final ArrayDeque<WeakReference<ParallelPanel>> pending = new ArrayDeque<>();
    private ParallelQueries() {}
    static void enqueue(ParallelPanel panel) {
        if (panel.queued || pending.size() >= 128) return;
        panel.queued = true;
        pending.addLast(new WeakReference<>(panel));
    }
    static void clear() { pending.clear(); }
    static boolean empty() { return pending.isEmpty(); }
    static void run(long end) {
        for (int left = 8; left > 0 && !pending.isEmpty(); left--) {
            var page = pending.removeFirst().get();
            if (page != null) {
                page.queued = false;
                try { page.refresh(); }
                catch (RuntimeException ex) { ParallelSignals.errors++; }
            }
            if (System.nanoTime() >= end) break;
        }
    }
}

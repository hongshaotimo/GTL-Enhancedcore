package com.gtl.enhancedcore.common.faulthistory;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import net.minecraft.server.MinecraftServer;

/** One queue shared by both UI hosts and the incremental ranker. No world references retained. */
public final class FaultQueue {
    private FaultQueue() {}
    public interface Source { void sync(MinecraftServer server); }
    private static final ArrayDeque<WeakReference<Source>> requests = new ArrayDeque<>();
    private static boolean rankFirst;
    private static long renderNanos = 180_000L, rankNanos = 50_000L;
    static final int LIMIT = 128;
    static final long BUDGET = 300_000L;
    public static boolean offer(Source source) {
        if (requests.size() >= LIMIT) return false;
        requests.addLast(new WeakReference<>(source));
        return true;
    }
    static void service(MinecraftServer server) {
        if (requests.isEmpty() && !FaultRanking.pending()) return;
        long start = System.nanoTime(), now = start;
        for (int step = 0; step < 24; step++) {
            if (requests.isEmpty() && !FaultRanking.pending()) break;
            boolean render = !FaultRanking.pending() || !requests.isEmpty() && !rankFirst;
            // One turn is guaranteed, even after a slow first render. Leave room for the
            // next whole step rather than starting another page at the very end of a tick.
            if (step > 0 && now - start + (render ? renderNanos : rankNanos) >= BUDGET) break;
            if (render) {
                var next = requests.removeFirst().get();
                if (next != null) try { next.sync(server); }
                catch (RuntimeException unavailable) { FaultRuntime.failures++; }
                rankFirst = true;
            } else {
                FaultRanking.step();
                rankFirst = false;
            }
            long after = System.nanoTime();
            long elapsed = Math.clamp(after - now, 1_000L, BUDGET);
            if (render) renderNanos = Math.max(elapsed, (renderNanos * 3 + elapsed) / 4);
            else rankNanos = Math.max(elapsed, (rankNanos * 3 + elapsed) / 4);
            now = after;
        }
    }
    static void clear() {
        requests.clear();
        FaultRanking.clear();
        rankFirst = false;
        renderNanos = 180_000L;
        rankNanos = 50_000L;
    }
}

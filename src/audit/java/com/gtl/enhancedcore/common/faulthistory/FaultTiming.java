package com.gtl.enhancedcore.common.faulthistory;

import com.gtl.enhancedcore.common.production.ProductionNetwork;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLongArray;

/** Overlay only. Mutations of the observer counters run on the server thread, packets on either thread. */
public final class FaultTiming {
    private static final long[] clocks = new long[10];
    private static int queueSteps;
    private static final AtomicLongArray net = new AtomicLongArray(12);
    private static final Field queue = access(FaultQueue.class, "requests");
    private static final Field rank = access(FaultRanking.class, "work");
    private static final Field sessions = access(ProductionNetwork.class, "sessions");

    private static Field access(Class<?> type, String key) {
        try {
            var field = type.getDeclaredField(key);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    public static void add(int slot, long nanos) {
        clocks[slot] += nanos;
        clocks[slot + 5]++;
    }
    static void step() { queueSteps++; }
    public static void packet(int slot, int bytes) {
        net.incrementAndGet(slot);
        net.addAndGet(slot + 4, bytes);
        net.accumulateAndGet(slot + 8, bytes, Math::max);
    }
    public static long[] read() throws IllegalAccessException {
        var out = Arrays.copyOf(clocks, 32);
        Arrays.fill(clocks, 0);
        out[8] = queueSteps;
        queueSteps = 0;
        for (int i = 0; i < net.length(); i++) out[i + 10] = net.getAndSet(i, 0);
        var book = FaultRuntime.book;
        if (book != null) {
            out[22] = book.devices.size();
            out[23] = book.active;
            out[24] = book.archived.size();
            out[25] = book.spans;
            out[26] = book.memory;
            out[27] = book.recent.size();
        }
        out[28] = ((Collection<?>)queue.get(null)).size();
        out[29] = ((Collection<?>)rank.get(null)).size();
        out[30] = ((Map<?, ?>)sessions.get(null)).size();
        out[31] = FaultRuntime.failures;
        return out;
    }
}

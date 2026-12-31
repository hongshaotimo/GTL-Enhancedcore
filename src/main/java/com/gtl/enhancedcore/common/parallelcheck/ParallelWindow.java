package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.Reason;
import java.util.Arrays;

/** One run per transition, never one sample per attempt. Tick numbers count server ticks, not machine steps. */
final class ParallelWindow {
    static final int WIDTH = 1200;
    private static final int SIZE = WIDTH + 1;
    private static final Reason[] VALUES = Reason.values();
    private final int[] end = new int[SIZE];
    // Only timestamps are circular, reason durations are compressed above. No allocation per tick.
    private final long[] nanos = new long[SIZE];
    private final int[] observedAt = new int[SIZE];
    private final byte[] cause = new byte[SIZE];
    private final boolean[] worked = new boolean[SIZE];
    private final int[] counts = new int[VALUES.length];
    private int head, size, start, last, working, samples;
    private long first, latest;

    /** No fresh execution means no fresh attribution. A measured idle tick is still a valid tick.
     * The broad meter classes do not prove a particular GT payment or a specific shortage. */
    static Reason classify(Reason reason, boolean fresh, String meterState) {
        if (meterState == null) return fresh ? reason : Reason.UNKNOWN;
        if ("paused".equals(meterState)) return Reason.PAUSED;
        if (fresh && reason != Reason.UNKNOWN && reason != Reason.PAUSED
                && (reason != Reason.IDLE || "idle".equals(meterState))) return reason;
        return switch (meterState) {
            case "idle" -> Reason.IDLE;
            case "working", "output", "power", "material", "conditions" -> Reason.OBSERVED;
            default -> Reason.UNKNOWN;
        };
    }
    void add(int tick, long now, Reason reason, boolean progress) {
        if (size != 0 && tick == last) return;
        if (size == 0 || tick < last || (long) tick - last > WIDTH) {
            Arrays.fill(counts, 0);
            head = size = working = samples = 0;
            last = start = tick - 1; first = latest = now;
        }
        trim(tick - WIDTH);
        int stamp = Math.floorMod(tick, SIZE);
        nanos[stamp] = now;
        observedAt[stamp] = tick;
        if (tick > last + 1) append(tick - 1, now, Reason.UNKNOWN, false);
        append(tick, now, reason, progress);
    }

    private void append(int tick, long now, Reason reason, boolean progress) {
        int n = tick - last;
        int i = (head + size + SIZE - 1) % SIZE;
        if (size == 0 || cause[i] != reason.ordinal() || worked[i] != progress) {
            i = (head + size++) % SIZE;
            cause[i] = (byte) reason.ordinal();
            worked[i] = progress;
        }
        end[i] = last = tick;
        latest = now;
        counts[reason.ordinal()] += n;
        if (reason != Reason.UNKNOWN) samples += n;
        if (progress) working += n;
    }

    private void trim(int boundary) {
        while (size > 0 && start < boundary) {
            int n = Math.min(boundary, end[head]) - start;
            counts[cause[head]] -= n;
            if (cause[head] != Reason.UNKNOWN.ordinal()) samples -= n;
            if (worked[head]) working -= n;
            start += n;
            int stamp = Math.floorMod(start, SIZE);
            if (observedAt[stamp] == start) first = nanos[stamp];
            else if (cause[head] == Reason.UNKNOWN.ordinal()) {
                // A boundary in an observation gap has no timestamp. Give only the measured span.
                int next = Math.floorMod(end[head] + 1, SIZE);
                if (observedAt[next] == end[head] + 1) first = nanos[next];
            }
            if (start == end[head]) { head = (head + 1) % SIZE; size--; }
        }
    }

    /** The current server tick may still get its end-of-tick observation. Never fabricate an idle tail. */
    void expireBefore(int tick) {
        if (size > 0 && tick > last && (long) tick - start > WIDTH + 1) trim(tick - 1 - WIDTH);
    }

    int ticks(Reason reason) { return counts[reason.ordinal()]; }
    int working() { return working; }
    int observed() { return samples; }
    int missing() { return WIDTH - samples; }
    int lastTick() { return last; }
    long elapsedMillis() { return Math.max(0, (latest - first) / 1_000_000); }
    int demand() {
        int n = 0;
        for (Reason r : VALUES) if (r.demand()) n += ticks(r);
        return n;
    }
    Reason main() {
        Reason best = Reason.UNKNOWN;
        int n = 0;
        for (Reason r : VALUES) if (r.demand() && ticks(r) > n) { best = r; n = ticks(r); }
        if (n > 0 || samples == 0) return best;
        if (ticks(Reason.OBSERVED) > Math.max(ticks(Reason.CANCELLED), Math.max(ticks(Reason.PAUSED), ticks(Reason.IDLE))))
            return Reason.OBSERVED;
        if (ticks(Reason.CANCELLED) > Math.max(ticks(Reason.PAUSED), ticks(Reason.IDLE))) return Reason.CANCELLED;
        return ticks(Reason.PAUSED) > ticks(Reason.IDLE) ? Reason.PAUSED : Reason.IDLE;
    }
}

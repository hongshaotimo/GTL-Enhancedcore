package com.gtl.enhancedcore.common.faulthistory;

import java.io.*;

/**
 * One time line for the whole save. A boundary belongs to the next tick. A stalled
 * tick, a pause or a restart contributes no observation. No per-machine samples.
 */
final class FaultClock {
    static final long HOUR = 3_600_000L;
    private static final int SIZE = 1 << 17, MASK = SIZE - 1, MAX_TICK = 250;
    private final long[] wall = new long[SIZE], seen = new long[SIZE], valid = new long[SIZE];
    long first, tick, now;
    private boolean resume = true;

    void step(long millis) {
        if (tick == 0) {
            first = tick = 1;
            wall[1] = now = millis;
        } else {
            int prev = (int)tick & MASK;
            long elapsed = millis - now;
            boolean ok = !resume && elapsed >= 0 && elapsed <= MAX_TICK;
            int n = (int)++tick & MASK;
            wall[n] = now = Math.max(now, millis);
            seen[n] = seen[prev] + (ok ? elapsed : 0);
            valid[n] = valid[prev] + (ok ? 1 : 0);
            if (tick - first >= SIZE) first++;
        }
        resume = false;
    }

    long wall(long at) { return wall[(int)Math.clamp(at, first, tick) & MASK]; }
    private long seen(long at) { return seen[(int)Math.clamp(at, first, tick) & MASK]; }
    private long valid(long at) { return valid[(int)Math.clamp(at, first, tick) & MASK]; }
    long duration(long start, long end) { return Math.max(0, seen(end) - seen(start)); }
    long ticks(long start, long end) { return Math.max(0, valid(end) - valid(start)); }
    long elapsed() { return seen[(int)tick & MASK]; }
    long effective() { return valid[(int)tick & MASK]; }

    private long before(long time) {
        long lo = first, hi = tick;
        while (lo < hi) {
            long mid = (lo + hi + 1) >>> 1;
            if (wall(mid) > time) hi = mid - 1;
            else lo = mid;
        }
        return lo;
    }

    private long integral(long millis) {
        long at = before(millis);
        return seen(at) + (at < tick && valid(at) < valid(at + 1) ? Math.max(0, millis - wall(at)) : 0);
    }

    Window window(long span) {
        long length = Math.clamp(span, 1L, HOUR);
        long from = now - length;
        return new Window(length, from, now, before(from), tick, integral(from), elapsed());
    }

    Window between(long from, long to) {
        long end = Math.min(now, to > 0 ? to : now);
        long begin = Math.max(now - HOUR, from > 0 ? from : now - HOUR);
        if (begin >= end) return null;
        return new Window(end - begin, begin, end, before(begin), before(end), integral(begin), integral(end));
    }

    record Window(long length, long from, long to, long firstTick, long lastTick, long baseline, long ceiling) {}

    long overlap(Window range, long start, long end) {
        return Math.max(0, Math.min(range.ceiling, seen(end)) - Math.max(range.baseline, seen(start)));
    }

    // Most intervals occupy exactly one byte. Gaps are independent of the number of devices.
    byte[] save() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            long at = before(now - HOUR);
            out.writeLong(at);
            out.writeLong(wall(at));
            for (; at < tick; at++) {
                if (valid(at) == valid(at + 1)) {
                    out.writeByte(255);
                    out.writeLong(wall(at + 1));
                } else out.writeByte((int)(wall(at + 1) - wall(at)));
            }
        }
        return bytes.toByteArray();
    }

    static FaultClock read(byte[] bytes) throws IOException {
        if (bytes.length < 16 || bytes.length > SIZE * 9 + 16) throw new IOException("clock size");
        var c = new FaultClock();
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            long at = in.readLong(), time = in.readLong();
            if (at <= 0 || at > Long.MAX_VALUE / 2 || time <= 0 || time > Long.MAX_VALUE / 2)
                throw new IOException("clock anchor");
            c.first = c.tick = at;
            c.wall[(int)at & MASK] = c.now = time;
            while (in.available() > 0) {
                if (c.tick - at >= SIZE - 1) throw new IOException("clock depth");
                int step = in.readUnsignedByte();
                if (step > MAX_TICK && step != 255) throw new IOException("tick gap");
                c.resume = step == 255;
                long next = c.resume ? in.readLong() : c.now + step;
                if (next < c.now || next > Long.MAX_VALUE / 2) throw new IOException("clock sequence");
                c.step(next);
            }
        }
        c.resume = true;
        return c;
    }
}

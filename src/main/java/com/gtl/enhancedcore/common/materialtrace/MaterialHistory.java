package com.gtl.enhancedcore.common.materialtrace;

import java.math.BigInteger;
import java.util.*;

/** Three independent time scales. Rounding the left edge up never includes a preceding bucket. */
public final class MaterialHistory<S> {
    public enum Kind { IN, OUT, PRODUCED, CONSUMED, DELIVERED, LEFTOVER, REFUND }
    public record Line<S>(S source, Kind kind, BigInteger count, long last) {}
    public record Totals<S>(long since, int precision, BigInteger in, BigInteger out,
                            List<Line<S>> sources, boolean partial) {}
    public record Hit<S>(long sequence, long time, long amount, S source) {}
    private static final int N = 61, MAX_CELLS = 960;
    private static final Kind[] KINDS = Kind.values();
    private static final int[] PRECISION = {1000, 10000, 60000};
    private final List<Bin<S>[]> rings = new ArrayList<>(3);
    private final ArrayDeque<Hit<S>> hits = new ArrayDeque<>(128);
    /** One server pool. Per-target bins and the first hit stay usable when optional detail runs out. */
    static final class Pool {
        private static final int CELL_BYTES = 768;
        private static final int MAX_BYTES = 48 * 1024 * 1024;
        private int bytes;
        boolean reserve() {
            if (bytes > MAX_BYTES - CELL_BYTES) return false;
            bytes += CELL_BYTES;
            return true;
        }
        void release(int n) { bytes -= n * CELL_BYTES; }
        int used() { return bytes; }
    }
    private final Pool pool;
    private final long begin;
    private int cells;
    private long sequence;
    private final Count received = new Count(), sent = new Count();

    private static final class Count {
        long small, last;
        BigInteger wide;
        void add(long n, long now) {
            if (wide != null || small > Long.MAX_VALUE - n) wide = value().add(BigInteger.valueOf(n));
            else small += n;
            last = now;
        }
        void merge(Count c) {
            long time = Math.max(c.last, last);
            if (c.wide == null) add(c.small, time);
            else { wide = value().add(c.wide); last = time; }
        }
        BigInteger value() { return wide == null ? BigInteger.valueOf(small) : wide; }
    }
    private static final class Bin<S> {
        long at = Long.MIN_VALUE;
        Count in = new Count(), out = new Count();
        final Map<S,Count[]> rows = new HashMap<>(4);
        boolean partial;
    }

    public MaterialHistory(long begin) { this(begin, new Pool()); }
    @SuppressWarnings("unchecked")
    MaterialHistory(long begin, Pool pool) {
        this.pool = pool;
        this.begin = begin;
        for (int ignored : PRECISION) rings.add((Bin<S>[]) new Bin<?>[N]);
    }
    void release() {
        pool.release(cells);
        cells = 0;
        hits.clear();
        for (var ring : rings) Arrays.fill(ring, null);
    }
    public long sequence() { return sequence; }
    public BigInteger net() { return received.value().subtract(sent.value()); }
    public List<Hit<S>> hits(long after, long until, int limit) {
        var result = new ArrayList<Hit<S>>();
        for (var h : hits) if (h.sequence > after && h.time < until && result.size() < limit) result.add(h);
        return List.copyOf(result);
    }
    public int size() { return cells + hits.size(); }
    /** Round cumulative boundaries, so all rows including the remainder account for exactly 100%. */
    public static int percent(BigInteger through, BigInteger total) {
        if (total.signum() <= 0) throw new IllegalArgumentException("Missing denominator");
        return through.multiply(BigInteger.valueOf(100)).add(total.shiftRight(1)).divide(total).intValueExact();
    }
    public void record(Kind kind, S source, long amount, long now, boolean listen) {
        if (amount <= 0 || now < begin) return;
        if (kind == Kind.IN) received.add(amount, now);
        if (kind == Kind.OUT) {
            sent.add(amount, now);
            if (listen) {
                if (hits.size() == 128) hits.removeFirst();
                hits.addLast(new Hit<>(++sequence, now, amount, source));
            }
        }
        for (int i = 0; i < rings.size(); i++) {
            long stamp = now / PRECISION[i];
            int index = (int)(stamp % N);
            var ring = rings.get(i);
            var bucket = ring[index];
            if (bucket == null || bucket.at != stamp) {
                if (bucket != null) {
                    pool.release(bucket.rows.size());
                    cells -= bucket.rows.size();
                }
                ring[index] = bucket = new Bin<>();
                bucket.at = stamp;
            }
            if (kind == Kind.IN) bucket.in.add(amount, now);
            if (kind == Kind.OUT) bucket.out.add(amount, now);
            if (source == null) continue;
            var row = bucket.rows.get(source);
            if (row == null) {
                if (cells >= MAX_CELLS || bucket.rows.size() >= 64 || !pool.reserve()) { bucket.partial = true; continue; }
                row = new Count[KINDS.length];
                bucket.rows.put(source, row);
                cells++;
            }
            int k = kind.ordinal();
            if (row[k] == null) row[k] = new Count();
            row[k].add(amount, now);
        }
    }

    public Totals<S> totals(int minutes, long now) {
        return totals(minutes, now, Long.MAX_VALUE);
    }
    Totals<S> totals(int minutes, long now, long until) {
        return totals(minutes, now, until, null);
    }
    /** Same interval and ME totals, with the evidence rows restricted to exactly one source.
     * At most 61 direct map lookups regardless of the number of sibling machines and batches. */
    public Totals<S> forSource(int minutes, long now, S source) {
        return totals(minutes, now, Long.MAX_VALUE, Objects.requireNonNull(source));
    }
    private static <S> void mergeSource(Map<S,Count[]> groups, S source, Count[] values) {
        var row = groups.computeIfAbsent(source, k -> new Count[KINDS.length]);
        for (int i = 0; i < values.length; i++) if (values[i] != null) {
            if (row[i] == null) row[i] = new Count();
            row[i].merge(values[i]);
        }
    }
    private Totals<S> totals(int minutes, long now, long until, S only) {
        int scale = switch (minutes) { case 1 -> 0; case 10 -> 1; case 60 -> 2; default -> throw new IllegalArgumentException(); };
        int width = PRECISION[scale];
        long first = Math.max(begin, Math.ceilDiv(now - minutes * 60000L, width) * width);
        var in = new Count();
        var out = new Count();
        Map<S, Count[]> bySource = new LinkedHashMap<>();
        boolean partial = false, stopped = false;
        int cellsRead = 0;
        for (var b : rings.get(scale)) {
            if (b == null || b.at < first / width || b.at > now / width) continue;
            in.merge(b.in);
            out.merge(b.out);
            partial |= b.partial;
            // Always finish the 61 aggregate bins. Bound the optional attribution separately.
            if (only != null) {
                var amounts = b.rows.get(only);
                if (amounts != null) mergeSource(bySource, only, amounts);
                continue;
            }
            if (stopped) continue;
            for (var e : b.rows.entrySet()) {
                if (++cellsRead % 64 == 0 && System.nanoTime() >= until) {
                    partial = stopped = true;
                    break;
                }
                mergeSource(bySource, e.getKey(), e.getValue());
            }
        }
        var lines = new ArrayList<Line<S>>();
        bySource.forEach((s, row) -> {
            for (int i = 0; i < row.length; i++) if (row[i] != null)
                lines.add(new Line<>(s, KINDS[i], row[i].value(), row[i].last));
        });
        return new Totals<>(first, width / 1000, in.value(), out.value(), List.copyOf(lines), partial);
    }
}

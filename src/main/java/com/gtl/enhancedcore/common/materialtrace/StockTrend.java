package com.gtl.enhancedcore.common.materialtrace;

import java.math.BigInteger;
import java.util.*;

/** Actual wall time, measured inventory, never projected recipe rates or a one-off withdrawal. */
public final class StockTrend {
    public record Estimate(String reason, long minutes, long perMinute) {
        public boolean known() { return minutes >= 0; }
    }
    private record Point(long time, long stock, BigInteger net) {}
    private final ArrayDeque<Point> series = new ArrayDeque<>();
    private String warmup = "short";
    public void reset(String reason) { series.clear(); warmup = reason; }
    public void sample(long now, long stock, BigInteger net) {
        var prior = series.peekLast();
        if (prior != null) {
            long gap = now - prior.time;
            if (gap < 0 || gap > 16000) reset("gap");
            else if (gap < 9500) return;
            else if (net != null && prior.net != null) {
                var unexpected = net.subtract(prior.net).subtract(BigInteger.valueOf(stock - prior.stock)).abs();
                if (unexpected.compareTo(BigInteger.valueOf(Math.max(1, Math.min(prior.stock, stock) / 100))) > 0)
                    reset("changed");
            }
        }
        series.addLast(new Point(now, stock, net));
        while (series.size() > 365) series.removeFirst();
    }
    public Long delta(long since, long stock) {
        // The stock observation must be close to the selected left edge, even after a topology change.
        for (var point : series) if (point.time >= since)
            return point.time - since <= 16000 ? stock - point.stock : null;
        return null;
    }
    public Estimate estimate(long stock) { return estimate(stock, Long.MIN_VALUE); }

    /** Shared samples must not reconstruct the part of an alert interval when its owner was offline. */
    public Estimate estimate(long stock, long since) {
        var it = series.descendingIterator();
        if (!it.hasNext()) return unknown(warmup);
        var end = it.next();
        long recent = end.stock - stock;
        int windows = 0, falling = 0, reversals = 0, jumps = 0;
        long[] rates = new long[10];
        long largest = 0;
        var last = end;
        while (it.hasNext() && windows < 10) {
            var start = it.next();
            if (start.time < since) break;
            if (start.stock > last.stock) largest = Math.max(largest, start.stock - last.stock);
            last = start;
            long elapsed = end.time - start.time;
            if (elapsed < 60000) continue;
            long drop = start.stock - end.stock;
            if (drop > 0) {
                if (largest > drop * .75 && largest > 1) jumps++;
                rates[falling++] = BigInteger.valueOf(drop).multiply(BigInteger.valueOf(60000))
                        .divide(BigInteger.valueOf(elapsed)).longValueExact();
            } else if (drop < 0) reversals++;
            windows++;
            largest = 0;
            end = start;
        }
        if (windows < 3) return unknown(warmup);
        if (jumps > 0) return unknown("spike");
        if (falling == 0) return unknown(reversals > 0 ? "rising" : "flat");
        if (falling * 4 < windows * 3 || reversals > 0) return unknown("unstable");
        Arrays.sort(rates, 0, falling);
        long median = rates[falling / 2];
        if (median < 1 || median < stock / 100000) return unknown("flat");
        if (recent > median * .75) return unknown("spike");
        if (recent < 0 && recent < -median * .25) return unknown("unstable");
        if (rates[0] < median * .5 || rates[falling - 1] > median * 2.0 || largest > median * .75)
            return unknown("unstable");
        return new Estimate("eta", Math.ceilDiv(stock, median), median);
    }
    private Estimate unknown(String reason) { return new Estimate(reason, -1, -1); }

    /** A negative threshold disables this edge. Zero means stock exactly zero. */
    public static final class Edge {
        private int lows, highs;
        private long cooldown;
        private boolean latched;
        public boolean test(long now, long value, long threshold) {
            if (threshold < 0 || value < 0) { lows = highs = 0; return false; }
            boolean low = threshold == 0 ? value == 0 : value < threshold;
            boolean recovered = value > threshold && value - threshold >= Math.ceilDiv(threshold, 10);
            lows = low ? Math.min(2, lows + 1) : 0;
            highs = recovered ? Math.min(2, highs + 1) : 0;
            if (highs >= 2) latched = false;
            if (lows < 2 || latched || now < cooldown) return false;
            latched = true;
            cooldown = now + 120000;
            return true;
        }
    }
}

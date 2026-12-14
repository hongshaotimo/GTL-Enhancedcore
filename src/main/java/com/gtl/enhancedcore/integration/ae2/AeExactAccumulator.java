package com.gtl.enhancedcore.integration.ae2;

import appeng.api.stacks.AEKey;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.gtlcore.gtlcore.integration.ae2.async.AEAccumulator;

import java.math.BigInteger;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Accessed under the existing accumulator monitor, including worker drains and blocking flushes. */
public final class AeExactAccumulator {
    private AeExactAccumulator() {}

    public static void add(ConcurrentHashMap<AEKey, LongAdder> acc, AEKey key, long amount) {
        if (key != null && amount != 0) acc.computeIfAbsent(key, ignored -> new Counter()).add(amount);
    }

    public static void submit(AEAccumulator accumulator, AeExactOutputBuffer batch) {
        synchronized (accumulator) {
            var acc = accumulator.getAcc();
            for (var it = batch.object2LongEntrySet().fastIterator(); it.hasNext();) {
                var entry = it.next();
                AEKey key = entry.getKey();
                BigInteger wide = batch.wideAmount(key);
                if (wide == null) accumulator.add(key, entry.getLongValue());
                else {
                    LongAdder existing = acc.get(key);
                    Counter counter = existing instanceof Counter c ? c : new Counter();
                    if (counter != existing && existing != null) counter.add(existing.sum());
                    counter.addWide(wide);
                    if (counter != existing) acc.put(key, counter);
                }
            }
        }
    }

    public static void drain(ConcurrentHashMap<AEKey, LongAdder> acc, Object2LongOpenHashMap<AEKey> destination) {
        for (var it = acc.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            AEKey key = entry.getKey();
            LongAdder counter = entry.getValue();
            BigInteger wide = counter instanceof Counter c ? c.wide : null;
            long amount = counter.sum();
            if (destination instanceof AeExactOutputBuffer exact) {
                if (wide == null) exact.addAmount(key, amount);
                else exact.addAmount(key, wide);
            } else {
                long previous = destination.getOrDefault(key, 0L);
                long sum = previous + amount;
                if (wide != null || AeAmounts.overflows(previous, amount, sum)) {
                    BigInteger total = BigInteger.valueOf(previous).add(wide == null ? BigInteger.valueOf(amount) : wide);
                    long batch = AeAmounts.project(total);
                    if (batch != previous) destination.put(key, batch);
                    BigInteger remaining = total.subtract(BigInteger.valueOf(batch));
                    if (remaining.signum() != 0) {
                        if (counter instanceof Counter c) c.set(remaining);
                        else {
                            Counter replacement = new Counter();
                            replacement.set(remaining);
                            entry.setValue(replacement);
                        }
                        continue;
                    }
                } else if (amount != 0) {
                    destination.put(key, sum);
                }
            }
            it.remove();
        }
    }

    private static final class Counter extends LongAdder {
        private BigInteger wide;

        @Override
        public void add(long amount) {
            long previous = super.sum();
            if (wide != null || AeAmounts.overflows(previous, amount, previous + amount)) {
                addWide(BigInteger.valueOf(amount));
            } else {
                super.add(amount);
            }
        }

        private void addWide(BigInteger amount) {
            set((wide == null ? BigInteger.valueOf(super.sum()) : wide).add(amount));
        }

        private void set(BigInteger amount) {
            super.reset();
            wide = amount.bitLength() > 63 ? amount : null;
            if (wide == null) super.add(amount.longValue());
        }

        @Override public long sum() { return wide == null ? super.sum() : AeAmounts.project(wide); }
        @Override public void reset() { super.reset(); wide = null; }
        @Override
        public long sumThenReset() {
            // The public LongAdder view has no place for the remainder of a destructive read.
            if (wide != null) throw new ArithmeticException("AE amount exceeds the long view; use drainTo");
            return super.sumThenReset();
        }
    }
}

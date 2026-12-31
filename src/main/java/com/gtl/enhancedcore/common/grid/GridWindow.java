package com.gtl.enhancedcore.common.grid;

import java.math.BigInteger;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** Exact 1200-tick sliding ledger. Each bucket stores at most one amount per account/controller. */
public final class GridWindow {
    static final int WIDTH = 1200;
    record Source(UUID id, ResourceLocation dimension, BlockPos pos, String type) {}
    record Key(UUID account, Source source) {}
    record Entry(Source source, String name, BigInteger eu) {}
    record Snapshot(int ticks, BigInteger total, BigInteger other, BigInteger unknown, List<Entry> top) {}
    private record Bucket(int tick, Map<Key, BigInteger> sums) {}
    private static final class Total {
        BigInteger amount = BigInteger.ZERO;
        String name = "";
    }
    private final Bucket[] ring = new Bucket[WIDTH];
    private final Map<Key, Total> totals = new HashMap<>();
    private int current, cursor, observed;
    GridWindow(int tick) { current = tick; }

    void advance(int now) {
        if (now == current) return;
        // Server ticks are signed ints. Use the elapsed duration and a ring cursor, so a
        // counter rollover does not evict unrelated buckets or reset the average.
        int elapsed = now - current;
        observed = elapsed < 0 ? 0 : elapsed >= WIDTH ? WIDTH : Math.min(WIDTH, observed + elapsed);
        if (elapsed >= WIDTH || elapsed < 0) {
            Arrays.fill(ring, null);
            totals.clear();
            current = now;
            return;
        }
        while (current != now) {
            current++;
            cursor = (cursor + 1) % WIDTH;
            int slot = cursor;
            Bucket expired = ring[slot];
            if (expired != null) {
                expired.sums.forEach(this::subtract);
                ring[slot] = null;
            }
        }
    }
    private void subtract(Key key, BigInteger eu) {
        var value = totals.get(key);
        value.amount = value.amount.subtract(eu);
        if (value.amount.signum() == 0) totals.remove(key);
    }
    void debit(int now, Key key, String name, BigInteger amount) {
        advance(now);
        int slot = cursor;
        if (ring[slot] == null) ring[slot] = new Bucket(now, new HashMap<>());
        ring[slot].sums.merge(key, amount, BigInteger::add);
        var value = totals.computeIfAbsent(key, ignored -> new Total());
        value.name = name;
        value.amount = value.amount.add(amount);
    }
    void reverse(int now, int tick, Key key, BigInteger amount) {
        advance(now);
        int age = now - tick;
        if (age < 0 || age >= WIDTH) return;
        var bucket = ring[Math.floorMod(cursor - age, WIDTH)];
        if (bucket == null || bucket.tick != tick) return;
        var paid = bucket.sums.getOrDefault(key, BigInteger.ZERO);
        if (paid.compareTo(amount) < 0) return;
        if (paid.equals(amount)) bucket.sums.remove(key);
        else bucket.sums.put(key, paid.subtract(amount));
        subtract(key, amount);
    }
    void rename(UUID id, String name) {
        totals.forEach((key, total) -> {
            if (key.source != null && id.equals(key.source.id)) total.name = name;
        });
    }

    Snapshot snapshot(int now, UUID account, java.util.function.Predicate<Source> mayLocate) {
        advance(now);
        BigInteger all = BigInteger.ZERO, unknown = BigInteger.ZERO;
        var order = Comparator.comparing(Entry::eu).reversed().thenComparing(e -> e.source.id);
        var heap = new PriorityQueue<Entry>(11, order.reversed());
        for (var pair : totals.entrySet()) {
            if (!pair.getKey().account.equals(account)) continue;
            var amount = pair.getValue().amount;
            all = all.add(amount);
            var source = pair.getKey().source;
            if (source == null) unknown = unknown.add(amount);
            else if (mayLocate.test(source)) {
                heap.add(new Entry(source, pair.getValue().name, amount));
                if (heap.size() > 10) heap.poll();
            }
        }
        var top = heap.stream().sorted(order).toList();
        BigInteger other = all.subtract(unknown);
        for (var e : top) other = other.subtract(e.eu);
        return new Snapshot(Math.max(1, observed), all, other, unknown, top);
    }
}

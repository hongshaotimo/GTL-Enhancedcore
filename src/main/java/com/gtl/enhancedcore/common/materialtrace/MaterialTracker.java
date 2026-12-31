package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import com.gtl.enhancedcore.common.machine.storage.*;
import com.gtl.enhancedcore.common.processreview.GridGeneration;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.gtlcore.gtlcore.integration.ae2.throughput.ThroughputMonitorStorageTracker;

/** A server-thread-only sampler. One index lookup by the grid's actual root, then by the full key. */
final class MaterialTracker {
    private static final long OFFSET = System.currentTimeMillis() - System.nanoTime() / 1_000_000;
    private static final Map<MEStorage,Network> subscriptions = new WeakHashMap<>();
    private static final Map<IGrid,Epoch> epochs = new WeakHashMap<>();
    // Fixed rings, trend samples and 128 hits are bounded separately by the target limit.
    private static final MaterialHistory.Pool history = new MaterialHistory.Pool();
    private static final ArrayDeque<Target> samples = new ArrayDeque<>();
    private static volatile Thread owner;
    private record Epoch(long topology, long id) {}
    static long now() { return OFFSET + System.nanoTime() / 1_000_000; }
    static long generation(IGrid grid) {
        if (grid == null) return 0;
        long topology = GridGeneration.of(grid).enhancedcore$topology();
        var value = epochs.get(grid);
        // A zero generation can never authorize a session, even on a server at the epoch cap.
        if (value == null && epochs.size() >= 8192) return 0;
        if (value == null || topology != value.topology) {
            value = new Epoch(topology, ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE));
            epochs.put(grid, value);
        }
        return value.id;
    }
    static final class Network {
        final WeakReference<IGrid> grid;
        final long generation;
        final Map<AEKey,Target> keys = new HashMap<>();
        Network(IGrid value) { grid = new WeakReference<>(value); generation = generation(value); }
        Target get(AEKey key) {
            var t = keys.get(key);
            return t != null && valid() ? t : null;
        }
        boolean valid() { return generation != 0 && generation == generation(grid.get()); }
    }
    static final class First {
        long sequence, time, amount;
        MaterialSource source;
    }
    static final class Target {
        final Network net;
        final AEKey key;
        final MaterialHistory<MaterialSource> history;
        final StockTrend trend = new StockTrend();
        final long begin;
        long version, topology, nextSample;
        int users, waiting;
        boolean partial;
        First first;
        Target(Network n, AEKey k, long now) {
            net = n;
            key = k;
            begin = now;
            history = new MaterialHistory<>(now, MaterialTracker.history);
            sample(now);
        }
        long stock() { return Math.max(0, net.grid.get().getStorageService().getCachedInventory().get(key)); }
        boolean virtual() {
            return CreativeTankStorage.supplies(key) && net.grid.get().getStorageService().getInventory()
                    instanceof CreativeFluidAvailability s && s.enhancedcore$hasCreativeFluids();
        }
        void sample(long now) {
            var grid = net.grid.get();
            if (grid == null) return;
            var revision = ThroughputMonitorStorageTracker.topologyVersion(grid.getStorageService().getInventory());
            if (topology != revision && nextSample != 0) trend.reset("changed");
            topology = revision;
            trend.sample(now, stock(), history.net());
            nextSample = now + 10000;
        }
        First listen() {
            waiting++;
            return first == null ? first = new First() : first;
        }
        void unlisten() {
            if (--waiting == 0) first = null;
        }
        void record(MaterialHistory.Kind kind, MaterialSource source, long amount) {
            if (amount <= 0) return;
            long time = now();
            history.record(kind, source, amount, time, waiting > 0);
            if (kind == MaterialHistory.Kind.OUT && first != null) {
                first.time = time;
                first.amount = amount;
                first.sequence = history.sequence();
                first.source = source;
                first = null;
            }
            version++;
        }
    }
    static boolean listening() { return owner == Thread.currentThread(); }
    static Network active(IGrid grid) {
        return grid == null ? null : subscriptions.get(grid.getStorageService().getInventory());
    }
    static Target find(MEStorage root, AEKey key) {
        var net = subscriptions.get(root);
        return net == null ? null : net.get(key);
    }
    static Target acquire(IGrid grid, AEKey key) {
        var root = grid.getStorageService().getInventory();
        var net = subscriptions.get(root);
        if (net == null || !net.valid() || net.grid.get() != grid) {
            if (subscriptions.size() >= 64 && net == null || samples.size() >= 256) return null;
            net = new Network(grid);
            if (net.generation == 0) return null;
            subscriptions.put(root, net);
        }
        var t = net.keys.get(key);
        if (t == null) {
            if (samples.size() >= 256) return null;
            t = new Target(net, key, now());
            net.keys.put(key, t);
            samples.addLast(t);
        }
        t.users++;
        owner = Thread.currentThread();
        return t;
    }
    static void release(Target t) {
        if (t == null || --t.users != 0) return;
        t.net.keys.remove(t.key, t);
        var grid = t.net.grid.get();
        if (grid != null && t.net.keys.isEmpty())
            subscriptions.remove(grid.getStorageService().getInventory(), t.net);
        samples.remove(t);
        t.history.release();
        if (samples.isEmpty()) { owner = null; MaterialEvents.reset(); }
    }
    static int size() { return samples.size(); }
    static void sample(long now, long until) {
        for (int i = Math.min(16, samples.size()); i > 0 && System.nanoTime() < until; i--) {
            var t = samples.removeFirst();
            samples.addLast(t);
            if (now >= t.nextSample && t.net.valid()) t.sample(now);
        }
    }
    static void clear() {
        owner = null;
        for (var t : samples) t.history.release();
        samples.clear();
        subscriptions.clear();
        epochs.clear();
        MaterialEvents.reset();
        MaterialJobs.clear();
    }
}

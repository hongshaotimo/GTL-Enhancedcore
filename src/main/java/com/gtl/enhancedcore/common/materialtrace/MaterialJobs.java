package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEFluidKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.production.StockControl;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.*;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import static com.gtl.enhancedcore.common.materialtrace.MaterialHistory.Kind.*;

/** A bounded inverted index of live buffers. Positions alone never establish attribution. */
final class MaterialJobs {
    private static final int LIMIT = 8192, MAX_LINKS = 65536, PER_JOB = 96;
    private static final LinkedHashMap<UUID, Entry> jobs = new LinkedHashMap<>();
    private static final Map<AEKey, NavigableMap<Long,Entry>> byKey = new HashMap<>();
    private static long nextEntry;
    private static final int MAX_BYTES = 24 * 1024 * 1024;
    private static int links, bytes, indexed;
    // Slot IDs and task UUIDs are local to a buffer. Only collided IDs need more than one lookup.
    private static final int MAX_SAME_ID = 8;
    private static volatile Thread server;
    private static int cost(AEKey key) {
        var tag = key instanceof AEItemKey item ? item.getTag()
                : key instanceof AEFluidKey fluid ? fluid.getTag() : null;
        int n = tag == null ? 0 : tag.sizeInBytes();
        return n < 0 || n > 16384 ? MAX_BYTES + 1 : 384 + n;
    }
    static boolean incomplete;

    // Normal retirements remove entries immediately. Keep unrelated chunk unloads bounded
    // without retaining worlds or introducing an idle tick scan.
    private static final ReferenceQueue<IvJob> lost = new ReferenceQueue<>();
    private static final class JobRef extends WeakReference<IvJob> {
        final UUID id;
        JobRef(IvJob job) { super(job, lost); id = job.id; }
    }
    private static void prune() {
        for (int i = 0; i < 4; i++) {
            var ref = (JobRef)lost.poll();
            if (ref == null) break;
            unlink(ref.id, ref);
        }
    }
    static final class Entry {
        // Internal cursor, never accepted from the wire. It is stable across removals.
        final long index = ++nextEntry;
        final WeakReference<MEPatternBufferPartMachine> buffer;
        final WeakReference<IvJob> job;
        final UUID identity;
        private Entry next;
        final Set<AEKey> keys = new HashSet<>();
        final Map<AEKey,Long> accepted;
        final Map<AEKey,Long> paid = new HashMap<>();
        final Map<AEKey,Long> lastPaid = new HashMap<>();
        final Map<AEKey,Boolean> fixed = new HashMap<>();
        MaterialSource source;
        int footprint;
        long batch;
        Entry(MEPatternBufferPartMachine b, IvJob j, boolean restored) {
            buffer = new WeakReference<>(b);
            job = new JobRef(j);
            identity = IvBuffers.state(b).identity;
            index(j.inventory);
            accepted = restored || !keys.containsAll(j.inventory.keySet()) ? Map.of() : Map.copyOf(j.inventory);
        }
        void index(AEKey key) {
            if (key == null || keys.contains(key)) return;
            int n = cost(key);
            if (keys.size() >= PER_JOB || links >= MAX_LINKS || n > MAX_BYTES - bytes) { incomplete = true; return; }
            bytes += n;
            footprint += n;
            keys.add(key);
            byKey.computeIfAbsent(key, k -> new TreeMap<>()).put(index, this);
            links++;
        }
        void index(Map<AEKey, Long> values) {
            if (values.size() > PER_JOB) { incomplete = true; return; }
            for (var k : values.keySet()) index(k);
        }
        void detach() {
            bytes -= footprint;
            for (var k : keys) {
                var group = byKey.get(k);
                if (group != null && group.remove(index, this)) {
                    links--;
                    if (group.isEmpty()) byKey.remove(k);
                }
            }
        }
        MaterialSource evidence(MetaMachine m, IvJob j) {
            if (source == null || source.owner() != m || source.batch != batch)
                source = MaterialSource.task(m, buffer.get(), j, batch);
            return source;
        }
        IGrid grid(IvJob j) {
            var b = buffer.get();
            if (b == null || j == null || j != job.get() || !b.getMainNode().isActive()) return null;
            var state = IvBuffers.state(b);
            if (state == null || !state.healthy() || !identity.equals(state.identity)
                    || !StockControl.sameNetwork(b, j)) return null;
            return b.getGrid();
        }
    }
    static void index(MEPatternBufferPartMachine b, IvJob j, boolean restored) {
        if (!(b.getLevel() instanceof net.minecraft.server.level.ServerLevel level) || !level.getServer().isSameThread()) return;
        server = Thread.currentThread();
        prune();
        int siblings = 0;
        for (var old = jobs.get(j.id); old != null;) {
            var next = old.next;
            var existing = old.job.get();
            var buffer = old.buffer.get();
            if (existing == j) {
                if (buffer != b) incomplete = true;
                return;
            }
            // A buffer rejects duplicate IDs on load. A second physical buffer may legitimately
            // hold an unrelated job with the same ID, even on the same controller.
            if (existing == null || buffer == null || buffer == b) unlink(j.id, old.job);
            else siblings++;
            old = next;
        }
        if (siblings >= MAX_SAME_ID) { incomplete = true; return; }
        if (indexed >= LIMIT) {
            var oldest = jobs.firstEntry();
            unlink(oldest.getKey(), oldest.getValue().job);
            incomplete = true;
        }
        var entry = new Entry(b, j, restored);
        entry.next = jobs.put(j.id, entry);
        indexed++;
        entry.index(j.virtual);
        entry.index(j.pending);
        entry.index(j.refunds);
        var receipt = MaterialOrders.receipt(j);
        if (receipt != null) {
            entry.index(receipt.inputs());
            entry.index(receipt.output());
        }
    }
    static Iterable<Entry> forKey(AEKey key, long after) {
        prune();
        var values = byKey.get(key);
        return values == null ? List.of() : after == 0 ? values.values() : values.tailMap(after, false).values();
    }
    private static void unlink(UUID task, Object token) {
        Entry before = null;
        for (var e = jobs.get(task); e != null; e = e.next) {
            if (e.job == token || e.job.get() == token) {
                if (before != null) before.next = e.next;
                else if (e.next == null) jobs.remove(task);
                else jobs.put(task, e.next);
                e.next = null;
                e.detach();
                indexed--;
                return;
            }
            before = e;
        }
    }
    /** A bare UUID must never pick an arbitrary peer. */
    static Entry get(UUID task) {
        var e = jobs.get(task);
        return e == null || e.next == null ? e : null;
    }
    static Entry exact(IvJob j) {
        for (var e = jobs.get(j.id); e != null; e = e.next)
            if (e.job.get() == j) return e;
        return null;
    }
    static Entry source(MaterialSource s) {
        var buffer = s.buffer();
        if (buffer == null || s.task == null) return null;
        for (var e = jobs.get(s.task); e != null; e = e.next)
            if (e.buffer.get() == buffer) return e;
        return null;
    }
    static Entry selected(UUID id, UUID dispatch, MetaMachine machine) {
        var head = jobs.get(id);
        // The normal path still checks every field in MaterialFacts.task.
        if (head == null || head.next == null) return head;
        Entry match = null;
        for (var e = head; e != null; e = e.next) {
            var b = e.buffer.get();
            var j = e.job.get();
            if (b == null || j == null || machine != null && IvBuffers.controller(b) != machine) continue;
            if (dispatch != null) {
                var r = MaterialOrders.receipt(j);
                if (r == null || !dispatch.equals(r.dispatch())) continue;
            }
            if (match != null) return null;
            match = e;
        }
        return match;
    }
    static void retire(IvJob j) {
        if (server == Thread.currentThread()) unlink(j.id, j);
    }
    static void consumed(Object owner, Object id, Map<? extends AEKey, Long> inputs) {
        if (server != Thread.currentThread() || !(owner instanceof MetaMachine machine)) return;
        Entry e;
        if (id instanceof IvJob actual) e = exact(actual);
        else if (id instanceof UUID task) {
            e = get(task);
            if (e == null) {
                if (jobs.containsKey(task)) incomplete = true;
                return;
            }
            var b = e.buffer.get();
            if (b == null || IvBuffers.controller(b) != machine) return;
        } else return;
        if (e == null) return;
        var job = e.job.get();
        if (job == null) return;
        e.batch = MaterialDetails.batch(machine, job);
        e.source = null;
        e.lastPaid.clear();
        if (inputs.size() > PER_JOB) incomplete = true;
        else for (var paid : inputs.entrySet()) {
            if (!e.keys.contains(paid.getKey())) {
                e.index(paid.getKey());
                if (!e.keys.contains(paid.getKey())) continue;
            }
            e.paid.merge(paid.getKey(), paid.getValue(), Math::addExact);
            e.lastPaid.put(paid.getKey(), paid.getValue());
        }
        if (!MaterialTracker.listening()) return;
        var net = MaterialTracker.active(e.grid(job));
        if (net == null) return;
        for (var input : inputs.entrySet()) {
            var t = net.get(input.getKey());
            if (t != null) t.record(CONSUMED, e.evidence(machine, job), input.getValue());
        }
    }
    static void complete(IvJob j) {
        if (server != Thread.currentThread()) return;
        var e = exact(j);
        if (e == null) return;
        // Called only after completeBatch validated and separated unused inputs.
        e.index(j.pending);
        if (!MaterialTracker.listening()) return;
        var net = MaterialTracker.active(e.grid(j));
        if (net == null) return;
        var machine = IvBuffers.controller(e.buffer.get());
        if (machine == null) return;
        for (var key : j.pending.keySet()) {
            var t = net.get(key);
            if (t != null) t.record(PRODUCED, e.evidence(machine, j), j.pendingProduct(key));
        }
    }
    static void delivered(IvJob j, AEKey key, long product, long unused, long refund) {
        var e = exact(j);
        if (e == null) return;
        var net = MaterialTracker.active(e.grid(j));
        var t = net == null ? null : net.get(key);
        if (t == null) return;
        var b = e.buffer.get();
        var machine = IvBuffers.controller(b);
        var source = e.evidence(machine == null ? b : machine, j);
        t.record(DELIVERED, source, product);
        t.record(LEFTOVER, source, unused);
        t.record(REFUND, source, refund);
    }
    static void clear() { server = null; nextEntry = 0; jobs.clear(); byKey.clear(); links = bytes = indexed = 0; incomplete = false; }
}

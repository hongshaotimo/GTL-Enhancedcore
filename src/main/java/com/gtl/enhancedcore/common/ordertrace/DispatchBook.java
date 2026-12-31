package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.*;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.lang.ref.WeakReference;
import java.math.BigInteger;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.cgse.core.GraphRecipe;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.MissingCraftingPlan;
import org.gtlcore.gtlcore.integration.ae2.graph.AeGraphPlan;

/** Server thread only. Links are authoritative. No world, CPU or provider is kept alive by the index. */
public final class DispatchBook {
    private DispatchBook() {}
    private static final int MAX_ORDERS = 2048, MAX_BRANCHES = 256;
    private static final LinkedHashMap<UUID, Order> ORDERS = new LinkedHashMap<>(32, .75f, true);
    private static final ThreadLocal<Attempt> CURRENT = new ThreadLocal<>();
    private static boolean warned;
    static long now() {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? 0 : server.getTickCount();
    }

    static void degraded(RuntimeException ex) {
        if (!warned) {
            warned = true;
            GTLEnhancedcore.LOGGER.warn("Order trace unavailable. Crafting remains under AE control.", ex);
        }
    }

    static final class Order {
        final UUID id;
        UUID planId = UUID.randomUUID();
        PlanTrace plan;
        WeakReference<ICraftingLink> link = new WeakReference<>(null);
        TraceFigures figures;
        final LinkedHashMap<UUID, Branch> branches = new LinkedHashMap<>();
        final Map<AEKey, Stall> clocks = new HashMap<>();
        final Map<String, Preflight> probes = new LinkedHashMap<>();
        boolean partial;
        long touched = now();
        int replans;
        Order(UUID id) { this.id = id; }
        void add(Branch branch) {
            if (!branches.containsKey(branch.id) && branches.size() >= MAX_BRANCHES) {
                var it = branches.values().iterator();
                boolean freed = false;
                while (it.hasNext()) {
                    var old = it.next();
                    var job = old.job.get();
                    if (job == null || job.done() || job.cancelled) {
                        it.remove();
                        freed = true;
                        break;
                    }
                }
                partial = true;
                if (!freed) return;
            }
            branches.put(branch.id, branch);
        }
    }

    record Preflight(AEKey key, IPatternDetails pattern, String reason, long at) {}

    public static void capacity(ICraftingLink link, GraphRecipe<AEKey> recipe, IPatternDetails pattern, String reason) {
        if (link == null) return;
        try {
            var order = ORDERS.get(link.getCraftingID());
            if (reason == null || reason.isBlank()) {
                if (order != null) order.probes.remove(recipe.binding());
                return;
            }
            if (order == null) order = order(link);
            if (order.probes.size() >= MAX_BRANCHES && !order.probes.containsKey(recipe.binding())) {
                order.probes.values().removeIf(p -> now() - p.at() > 200);
                if (order.probes.size() >= MAX_BRANCHES) { order.partial = true; return; }
            }
            AEKey key = pattern != null ? pattern.getPrimaryOutput().what()
                    : recipe.outputs().size() == 1 ? recipe.outputs().keySet().iterator().next() : null;
            order.probes.put(recipe.binding(), new Preflight(key, pattern, reason, now()));
        } catch (RuntimeException ex) { degraded(ex); }
    }

    static final class Stall {
        long last, since, elapsed, stored, waiting, pending;
        boolean observe(long time, long have, long active, long todo, boolean suspended) {
            boolean changed = have != stored || active != waiting || todo != pending;
            if (changed || last == 0 || suspended) {
                since = time;
                elapsed = 0;
            } else if (time - last <= 30) elapsed += time - last;
            last = time;
            stored = have;
            waiting = active;
            pending = todo;
            return elapsed >= 1200;
        }
    }

    static final class Branch {
        final UUID id;
        final UUID plan;
        final AEKey output;
        final WeakReference<ICraftingProvider> provider;
        final WeakReference<IvJob> job;
        final DispatchReceipt receipt;
        final IPatternDetails pattern;
        final Map<AEKey, Long> inputs;
        final Map<AEKey, Long> selected;
        final long first;
        final String rejection;
        final boolean accepted;
        final boolean uncertain;
        long lastAttempt, lastSeen, stalled, lastProgress;
        long operations, attempts = 1;
        long completed, running, awaiting = -1;
        int elapsed;
        BigInteger delivered = BigInteger.ZERO;
        Branch(Attempt a, boolean accepted, boolean uncertain) {
            id = a.id;
            plan = a.order.planId;
            output = a.output;
            provider = new WeakReference<>(a.provider);
            pattern = a.pattern;
            job = new WeakReference<>(a.job);
            receipt = a.job == null ? null : a.job.trace;
            inputs = a.inputs;
            selected = a.selected;
            first = lastAttempt = lastProgress = now();
            operations = a.operations;
            rejection = a.rejection;
            this.accepted = accepted;
            this.uncertain = uncertain;
        }
        void sample(IvJob current, long time, long cpuWaiting) {
            // For opaque endpoints a falling CPU wait count can suppress a warning for
            // this material, but is never proof that a particular provider returned it.
            if (current == null ? cpuWaiting < awaiting
                    : receipt.advanced > lastProgress || elapsed != current.elapsed || completed != current.completedOperations
                    || running != current.parallel || !delivered.equals(receipt.returned)) {
                if (current != null) {
                    elapsed = current.elapsed;
                    completed = current.completedOperations;
                    running = current.parallel;
                    delivered = receipt.returned;
                }
                lastProgress = time;
                stalled = 0;
            } else if (lastSeen > 0 && time - lastSeen <= 30) stalled += time - lastSeen;
            awaiting = cpuWaiting;
            lastSeen = time;
        }
    }

    private static final class Attempt {
        final UUID id;
        final Order order;
        final ICraftingProvider provider;
        final IPatternDetails pattern;
        final AEKey output;
        final long operations;
        final Map<AEKey, Long> inputs, selected;
        IvJob job;
        String rejection = "";
        Attempt(UUID id, Order order, ICraftingProvider provider, IPatternDetails pattern, AEKey output,
                long operations, Map<AEKey, Long> inputs, Map<AEKey, Long> selected) {
            this.id = id;
            this.order = order;
            this.provider = provider;
            this.pattern = pattern;
            this.output = output;
            this.operations = operations;
            this.inputs = inputs;
            this.selected = selected;
        }
        void finish(boolean success, boolean uncertain) {
            if (job == null) {
                // Repeated identical attempts on the same actual endpoint share a display row.
                for (var b : order.branches.values()) {
                    if (b.receipt != null || !order.planId.equals(b.plan) || b.provider.get() != provider
                            || !pattern.equals(b.pattern) || b.accepted != success || b.uncertain != uncertain
                            || b.operations != operations || !b.rejection.equals(rejection)
                            || !b.inputs.equals(inputs) || !b.selected.equals(selected)) continue;
                    b.lastAttempt = now();
                    b.attempts++;
                    if (success) { b.lastProgress = b.lastAttempt; b.stalled = 0; }
                    return;
                }
            }
            order.add(new Branch(this, success, uncertain));
        }
    }

    private static Order get(UUID id) {
        Order value = ORDERS.get(id);
        if (value == null) {
            if (ORDERS.size() >= MAX_ORDERS) ORDERS.pollFirstEntry();
            value = new Order(id);
            ORDERS.put(id, value);
        }
        value.touched = now();
        return value;
    }
    /** Material lookups must never create an empty order for a pruned or legacy CPU. */
    static Order recorded(UUID id) { return ORDERS.get(id); }

    static Order order(ICraftingLink link) {
        var value = get(link.getCraftingID());
        if (value.link.get() != link) {
            value.link = new WeakReference<>(link);
            value.figures = null;
        }
        return value;
    }

    public static void submitted(ICraftingLink link, ICraftingPlan supplied) {
        if (link == null) return;
        try {
            var order = order(link);
            ICraftingPlan plan = supplied instanceof MissingCraftingPlan missing ? missing.delegate() : supplied;
            UUID next = plan instanceof AeGraphPlan graph ? graph.id() : UUID.randomUUID();
            if (next.equals(order.planId)) return;
            if (order.plan != null) order.replans++;
            order.planId = next;
            order.probes.clear();
            // A replan is not a delivery. Preserve the observed stalls for unchanged keys.
            if (order.clocks.size() > MAX_BRANCHES) order.clocks.keySet().removeIf(key -> !key.equals(plan.finalOutput().what()));
            order.plan = PlanTrace.capture(plan);
        } catch (RuntimeException ex) { degraded(ex); }
    }

    public static boolean push(ICraftingLink link, ICraftingProvider provider, IPatternDetails pattern,
                               KeyCounter[] input, long operations, Map<AEKey, Long> selected, BooleanSupplier original) {
        Attempt previous = CURRENT.get(), attempt = null;
        try {
            if (link != null && operations > 0) {
                var order = order(link);
                var actual = new LinkedHashMap<AEKey, Long>();
                outer: for (var group : input) {
                    if (group == null) continue;
                    for (var entry : group) {
                        if (actual.size() >= 64) { order.partial = true; break outer; }
                        if (entry.getLongValue() > 0) actual.merge(entry.getKey(), entry.getLongValue(), Math::addExact);
                    }
                }
                if (selected != null && selected.size() > 64) order.partial = true;
                attempt = new Attempt(UUID.randomUUID(), order, provider, pattern, pattern.getPrimaryOutput().what(),
                        operations, Map.copyOf(actual), selected == null || selected.size() > 64 ? Map.of() : Map.copyOf(selected));
            }
        } catch (RuntimeException ex) { degraded(ex); }
        CURRENT.set(attempt);
        boolean accepted = false, returned = false;
        try {
            accepted = original.getAsBoolean();
            returned = true;
            return accepted;
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
            if (attempt != null) {
                try { attempt.finish(accepted, !returned); }
                catch (RuntimeException ex) { degraded(ex); }
            }
        }
    }

    public static void accepted(MEPatternBufferPartMachine buffer, WorkableMultiblockMachine machine,
                                IPatternDetails pattern, IvJob job) {
        var a = CURRENT.get();
        if (a == null || a.provider != buffer || a.pattern != pattern || a.job != null) {
            com.gtl.enhancedcore.common.materialtrace.MaterialEvents.accepted(buffer, job, false);
            return;
        }
        try {
            job.trace = new DispatchReceipt(a.order.id, a.order.planId, a.id, IvBuffers.state(buffer).identity,
                    DispatchReceipt.identify(machine), machine.getPos(), a.output, a.operations, a.inputs);
            a.job = job;
        } catch (RuntimeException ex) { degraded(ex); }
        com.gtl.enhancedcore.common.materialtrace.MaterialEvents.accepted(buffer, job, false);
    }

    /** Only the accepting call may borrow the plan goal. Do not create or touch the LRU on a read. */
    static appeng.api.stacks.GenericStack acceptingGoal(IvJob job) {
        var a = CURRENT.get();
        return a == null || a.job != job || a.order.plan == null || job.trace == null
                || !a.order.planId.equals(job.trace.plan) ? null : a.order.plan.target;
    }

    public static void refused(Object provider, String reason) {
        var a = CURRENT.get();
        if (a != null && a.provider == provider && reason != null) a.rejection = reason;
    }

    public static void restore(MEPatternBufferPartMachine buffer) {
        try {
            var state = IvBuffers.state(buffer);
            for (var job : state.jobs) {
                com.gtl.enhancedcore.common.materialtrace.MaterialEvents.accepted(buffer, job, true);
                var receipt = job.trace;
                if (receipt == null || !receipt.buffer.equals(state.identity)) continue;
                var order = get(receipt.order);
                var old = order.branches.get(receipt.dispatch);
                if (old != null && old.job.get() == job) continue;
                if (order.plan == null) order.planId = receipt.plan;
                var a = new Attempt(receipt.dispatch, order, buffer, null, receipt.output, receipt.operations, receipt.inputs, Map.of());
                a.job = job;
                order.add(new Branch(a, true, false));
            }
        } catch (RuntimeException ex) { degraded(ex); }
    }
    static void sweep(long now) {
        ORDERS.values().removeIf(o -> {
            var link = o.link.get();
            if (link != null) return link.isDone() || link.isCanceled();
            if (now - o.touched <= 12000) return false;
            // A loaded buffer can restore the receipt before the first viewer
            // opens the CPU. Do not discard that join while the task is alive.
            for (var b : o.branches.values())
                if (b.receipt != null && !b.receipt.retired && b.job.get() != null) return false;
            return true;
        });
    }
    static void clear() { ORDERS.clear(); TraceFigures.clear(); CURRENT.remove(); warned = false; }
}

package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.stacks.AEKey;
import com.google.common.collect.MapMaker;
import com.gtl.enhancedcore.mixin.ordertrace.ExtendedTasks;
import java.lang.ref.WeakReference;
import java.util.*;
import org.gtlcore.gtlcore.mixin.ae2.logic.ExecutingCraftingJobAccessor;
import org.gtlcore.gtlcore.mixin.ae2.logic.ExecutingCraftingJobTaskProgressAccessor;

/** Lazy read-only numbers shared across viewers of one order in one server tick.
 * Contains no player permissions, positions, display names or menu references. */
public final class TraceFigures {
    public interface LegacyJob { long trace$remaining(); }
    private static final Map<ICraftingLink, WeakReference<LegacyJob>> JOBS = new MapMaker().weakKeys().makeMap();
    public static void track(ICraftingLink link, LegacyJob job) {
        if (link != null) JOBS.put(link, new WeakReference<>(job));
    }
    static void clear() { JOBS.clear(); }
    private final WeakReference<LegacyJob> source;
    final long tick = DispatchBook.now();
    final Map<AEKey, Integer> reasons = new HashMap<>();
    final Map<AEKey, Long> holding = new HashMap<>(), returning = new HashMap<>();
    private final Map<AEKey, Long> pending = new HashMap<>();
    private boolean visited;
    boolean partial;

    TraceFigures(ICraftingLink link) { source = JOBS.get(link); }

    long remaining(long graphAmount) {
        var job = source == null ? null : source.get();
        return job == null ? graphAmount : job.trace$remaining();
    }

    // The status page may already have these totals. A material lookup must not walk a large
    // legacy plan just to annotate one item as pending. This never limits the native order page.
    boolean canReadMaterialPending() {
        if (source == null || visited) return true;
        var job = source.get();
        if (job instanceof ExtendedTasks ext) return ext.trace$tasks().size() <= 128;
        return job instanceof ExecutingCraftingJobAccessor basic && basic.getTasks().size() <= 128;
    }
    long pending(AEKey key, java.util.function.ToLongFunction<AEKey> graph) {
        if (source == null) return pending.computeIfAbsent(key, graph::applyAsLong);
        if (!visited) {
            visited = true;
            var job = source.get();
            if (job instanceof ExtendedTasks ext) {
                for (var task : ext.trace$tasks().object2LongEntrySet())
                    if (!count(task.getKey(), task.getLongValue())) break;
            } else if (job instanceof ExecutingCraftingJobAccessor basic) {
                for (var task : basic.getTasks().entrySet())
                    if (!count(task.getKey(), ((ExecutingCraftingJobTaskProgressAccessor)task.getValue()).getValue())) break;
            } else partial = true;
        }
        return partial ? -1 : pending.getOrDefault(key, 0L);
    }

    private int budget = PlanTrace.MAX_EDGES;
    private boolean count(IPatternDetails detail, long runs) {
        try {
            if (--budget < 0) { partial = true; return false; }
            for (var stack : detail.getOutputs()) {
                if (--budget < 0) { partial = true; return false; }
                pending.merge(stack.what(), Math.multiplyExact(stack.amount(), runs), Math::addExact);
            }
            return true;
        } catch (ArithmeticException overflow) {
            partial = true;
            return false;
        }
    }
}

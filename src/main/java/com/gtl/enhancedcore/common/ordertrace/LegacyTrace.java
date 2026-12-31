package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.*;
import appeng.crafting.CraftingCalculation;
import com.google.common.collect.MapMaker;
import java.util.*;
import java.util.concurrent.ConcurrentMap;

/** The LEGACY worker sees only the candidate AE itself just rejected. No network or world lookup here. */
public final class LegacyTrace {
    private LegacyTrace() {}
    record Candidate(AEKey requested, AEItemKey definition, Map<AEKey, Long> inputs, Map<AEKey, Long> outputs) {}
    record Failed(List<Candidate> candidates, boolean partial) {}
    private static final ConcurrentMap<CraftingCalculation, List<Candidate>> ATTEMPTS = new MapMaker().weakKeys().makeMap();
    private static final ConcurrentMap<ICraftingPlan, Failed> SIMULATIONS = new MapMaker().weakKeys().makeMap();

    public static void recursion(CraftingCalculation job, AEKey required, IPatternDetails pattern) {
        try {
            var candidates = ATTEMPTS.computeIfAbsent(job, ignored -> new ArrayList<>());
            if (candidates.size() >= 65 || pattern.getInputs().length > 64 || pattern.getOutputs().length > 64) return;
            var inputs = new LinkedHashMap<AEKey, Long>();
            var outputs = new LinkedHashMap<AEKey, Long>();
            for (var input : pattern.getInputs()) {
                var options = input.getPossibleInputs();
                if (options.length != 1) return;
                var item = options[0];
                if (item.what().equals(input.getRemainingKey(item.what()))) continue;
                inputs.merge(item.what(), Math.multiplyExact(item.amount(), input.getMultiplier()), Math::addExact);
            }
            for (var output : pattern.getOutputs()) outputs.merge(output.what(), output.amount(), Math::addExact);
            if (!outputs.containsKey(required)) return;
            var entry = new Candidate(required, pattern.getDefinition(), Map.copyOf(inputs), Map.copyOf(outputs));
            if (!candidates.contains(entry)) candidates.add(entry);
        } catch (RuntimeException ignored) {
            // Optional metadata from third-party patterns must not change recursion filtering.
        }
    }

    public static void finish(CraftingCalculation job, ICraftingPlan plan) {
        var attempts = ATTEMPTS.remove(job);
        if (plan != null && attempts != null && !attempts.isEmpty() && plan.simulation())
            SIMULATIONS.put(plan, new Failed(List.copyOf(attempts.subList(0, Math.min(64, attempts.size()))), attempts.size() > 64));
    }
    static Failed failed(ICraftingPlan plan) { return SIMULATIONS.get(plan); }
    static void clear() { ATTEMPTS.clear(); SIMULATIONS.clear(); }
}

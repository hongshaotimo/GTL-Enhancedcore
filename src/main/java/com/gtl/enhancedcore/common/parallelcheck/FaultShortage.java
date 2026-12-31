package com.gtl.enhancedcore.common.parallelcheck;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import java.math.BigInteger;

/** Read the exact proof already produced for this rejected attempt. Never run the matcher again. */
public record FaultShortage(AEKey material, BigInteger required, BigInteger available, boolean fixed) {
    public enum Evidence { NONE, OFFLINE, COMPUTATION, LOCAL_SHARED, GRID_SHARED, GRID_LOW, GRID_PAYMENT }
    /** Only this turn's decision. An earlier balance or failed grant must not classify a new attempt. */
    public static Evidence evidence(Object machine, IvJob job) {
        var host = ParallelSignals.find(machine);
        var r = host == null ? null : host.jobs.get(job.id);
        if (r == null || r.job == null || r.job.get() != job || r.rejectedTurn != host.turn) return Evidence.NONE;
        if (r.reason == ParallelDecision.Reason.OFFLINE) return Evidence.OFFLINE;
        if (r.reason == ParallelDecision.Reason.COMPUTATION) return Evidence.COMPUTATION;
        if (r.reason != ParallelDecision.Reason.POWER || !r.checked || r.powerTick != host.tick
                || r.required == null || r.required.signum() <= 0) return Evidence.NONE;
        if (r.supply == ParallelDecision.Supply.LOCAL && r.input != null) {
            if (r.mode == ParallelDecision.Mode.ISOLATED) {
                // This eligible task got zero, while others actually paid out of this turn's local budget.
                if (r.input.signum() > 0 && r.machinePaid != null && r.machinePaid.signum() > 0
                        && r.bufferEU != null && r.bufferEU.signum() > 0) return Evidence.LOCAL_SHARED;
            } else if (r.installed > 0 && r.required.compareTo(BigInteger.valueOf(r.installed)) <= 0
                    && r.input.compareTo(r.required) < 0 && r.bufferEU != null && r.bufferEU.compareTo(r.required) >= 0)
                return Evidence.LOCAL_SHARED;
        } else if (r.supply == ParallelDecision.Supply.GRID && r.available != null) {
            if (r.mode == ParallelDecision.Mode.ISOLATED && r.available.signum() > 0
                    && r.machinePaid != null && r.machinePaid.signum() > 0) return Evidence.GRID_SHARED;
            return r.required.compareTo(r.available) > 0 ? Evidence.GRID_LOW : Evidence.GRID_PAYMENT;
        }
        return Evidence.NONE;
    }
    private static ParallelRecord failed(Object machine, IvJob job) {
        var host = ParallelSignals.find(machine);
        var r = host == null ? null : host.jobs.get(job.id);
        if (r == null || r.job == null || r.job.get() != job || r.rejectedTurn != host.turn
                || r.bounds.number != host.turn || r.bounds.fit != 0 || r.bounds.limit <= 0) return null;
        return r;
    }
    /** Stable only while 02's exact input masks, quantities and recipe are unchanged. */
    public static Object marker(Object machine, IvJob job) {
        var r = failed(machine, job);
        return r == null ? null : r.memo;
    }
    public static FaultShortage get(Object machine, IvJob job) {
        var r = failed(machine, job);
        if (r == null) return null;
        var v = r.limiting();
        if (v == null || v.partial() || v.ambiguous() || v.chance() || v.joint()) return null;
        var required = v.each().add(v.fixed());
        if (required.compareTo(v.available()) <= 0) return null;
        boolean fixed = v.fixed().signum() > 0 && v.each().signum() == 0;
        AEKey key = v.key();
        if (key == null && v.available().signum() == 0) key = uniqueNeed(job, r, v);
        return new FaultShortage(key, required, v.available(), fixed);
    }

    /** With zero candidates there is no supply key. Use a unique recipe input only when the
     * already-proven needs are still in one-to-one order. Never expand a choice into a claim. */
    private static AEKey uniqueNeed(IvJob job, ParallelRecord r, MaterialBound<AEKey> v) {
        int count = 0;
        for (var list : job.recipe.inputs.values()) count += list.size();
        if (count != r.materials.size()) return null;
        int index = 0;
        for (var entry : job.recipe.inputs.entrySet()) for (var content : entry.getValue()) {
            var row = r.materials.get(index++);
            if (row.joint() || row.ambiguous()) return null;
            if (row != v) continue;
            if (entry.getKey() == ItemRecipeCapability.CAP) {
                var stacks = ItemRecipeCapability.CAP.of(content.content).getItems();
                return stacks.length != 1 || stacks[0].isEmpty() ? null : AEItemKey.of(stacks[0]);
            }
            if (entry.getKey() == FluidRecipeCapability.CAP) {
                var stacks = FluidRecipeCapability.CAP.of(content.content).getStacks();
                return stacks.length != 1 || stacks[0].isEmpty() ? null : IvRecipeInputs.fluidKey(stacks[0]);
            }
            return null;
        }
        return null;
    }
}

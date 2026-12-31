package com.gtl.enhancedcore.common.machine.dt3;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.OverclockingLogic;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.logic.OCParams;
import com.gregtechceu.gtceu.api.recipe.logic.OCResult;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import com.gtladd.gtladditions.utils.recipe.RecipeCalculationHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;

/** The same DT-3 overclock and parallel calculation for loose ingredients and IV batches.
 * A share is a hatch allocation. Sub-tick copies do not consume additional hatch shares. */
public record Dt3Order(GTRecipe recipe, long eut, int shares, long copies) {
    static long eut(GTRecipe recipe) {
        long total = 0;
        for (Content entry : recipe.tickInputs.getOrDefault(EURecipeCapability.CAP, List.of())) {
            long amount = EURecipeCapability.CAP.of(entry.content);
            if (amount < 0) throw new ArithmeticException("Negative DT-3 EU");
            total = Math.addExact(total, amount);
        }
        return total;
    }

    static Dt3Order plan(GTRecipe base, int extras, Dt3Power power, long overclock, long limit, Predicate<GTRecipe> fits) {
        long raw = eut(base);
        if (!power.permitsVoltage(raw)) return null;
        // One ordinary two-amp hatch keeps its nominal tier, as before; only a complete
        // fourfold power step may unlock a higher physical overclock. The machine cap still wins.
        long nominal = power.voltage(), rate = power.rate();
        long allowed = nominal > 0 && rate / nominal >= 4 ? rate : nominal;
        return plan(base, extras, raw, Math.min(allowed, overclock), limit, power::canPay, fits);
    }

    /** A connected station pays this order through the native wireless ledger, never the physical hatches. */
    static Dt3Order wireless(GTRecipe base, int extras, long budget, long limit, Predicate<GTRecipe> fits) {
        return plan(base, extras, eut(base), budget, limit, value -> value <= budget, fits);
    }

    private static Dt3Order plan(GTRecipe base, int extras, long raw, long budget, long limit,
                                 java.util.function.LongPredicate canPay, Predicate<GTRecipe> fits) {
        if (!canPay.test(raw)) return null;
        // Native GT considers the available overclock power, not the voltage printed on a single amp.
        // Admission above still checks the actual hatch voltage; each accepted tick is still charged.
        for (long ceiling = Math.max(raw, budget);; ceiling = Math.max(raw, ceiling / 4)) {
            var order = choose(base, extras, limit, fits, raw, ceiling, canPay);
            if (order != null || ceiling == raw) return order;
        }
    }

    private static Dt3Order choose(GTRecipe base, int extras, long limit, Predicate<GTRecipe> fits,
                                   long raw, long ceiling, java.util.function.LongPredicate canPay) {
        var timing = new OCResult();
        if (raw == 0) timing.init(0L, base.duration, 0);
        else RecipeHelper.applyOverclock(OverclockingLogic.PERFECT_OVERCLOCK_SUBTICK, base, ceiling, new OCParams(), timing);

        int sub = Math.max(1, timing.getParallel());
        while (true) {
            Dt3Order best = null;
            int lo = 1, hi = (int) Math.min(1L + extras, limit / sub);
            while (lo <= hi) {
                int shares = lo + (hi - lo) / 2;
                try {
                    long copies = Math.multiplyExact((long) shares, sub);
                    long eu = Math.multiplyExact(timing.getEut(), copies);
                    if (canPay.test(eu)) {
                        var scaled = scale(base, copies, Math.max(1, timing.getDuration()), eu);
                        if (fits.test(scaled)) {
                            best = new Dt3Order(scaled, eu, shares, copies);
                            if (shares == Integer.MAX_VALUE) break;
                            lo = shares + 1;
                            continue;
                        }
                    }
                } catch (ArithmeticException overflow) {
                    // Try a smaller representable batch before falling back to fewer sub-tick copies.
                }
                hi = shares - 1;
            }
            if (best != null || sub == 1) return best;
            sub = Math.max(1, sub / 2);
        }
    }

    private static GTRecipe scale(GTRecipe base, long copies, int duration, long eu) {
        for (var map : List.of(base.inputs, base.outputs)) for (var entry : map.entrySet()) {
            for (var content : entry.getValue()) {
                if (content.chance <= 0) continue;
                long amount = entry.getKey() == ItemRecipeCapability.CAP
                        ? IvRecipeInputs.itemAmount(ItemRecipeCapability.CAP.of(content.content))
                        : FluidRecipeCapability.CAP.of(content.content).getAmount();
                Math.multiplyExact(amount, copies);
            }
        }
        var source = base.copy();
        var recipe = copies == 1 ? source : RecipeCalculationHelper.INSTANCE.multipleRecipe(source, copies);
        recipe.data = base.data.copy();
        recipe.id = base.id;
        recipe.duration = duration;
        recipe.tickInputs.clear();
        if (eu > 0) recipe.tickInputs.put(EURecipeCapability.CAP,
                new ArrayList<>(List.of(new Content(eu, 10_000, 10_000, 0, null, null))));
        IGTRecipe.of(recipe).setRealParallels(copies);
        return recipe;
    }
}

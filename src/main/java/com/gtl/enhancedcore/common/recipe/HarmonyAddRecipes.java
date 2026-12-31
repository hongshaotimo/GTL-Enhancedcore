package com.gtl.enhancedcore.common.recipe;

import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtladd.gtladditions.api.machine.IHarmonyMachineExtension;
import com.gtladd.gtladditions.mixin.gtlcore.machine.HarmonyMachineAccessor;
import com.gtladd.gtladditions.utils.recipe.RecipeCalculationHelper;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import org.gtlcore.gtlcore.api.machine.trait.ILockRecipe;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;
import org.gtlcore.gtlcore.api.recipe.IAdditionalRecipeIterator;
import org.gtlcore.gtlcore.api.recipe.IParallelLogic;
import org.gtlcore.gtlcore.api.recipe.RecipeRunner;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.HarmonyMachine;

/** ADD allocation for the Eye of Harmony only. */
public final class HarmonyAddRecipes {
    public static final int THREADS = 2;
    public static final int PARALLEL = 5;
    public static final String RECIPE_COUNT = "gtleHarmonyAddRecipeCount";

    private HarmonyAddRecipes() {}

    public static boolean enabled(MetaMachine machine) {
        if (!MachineOverrideConfig.current().enhanceOriginalMachines()) return false;
        var id = machine.getDefinition().getId();
        return id.getNamespace().equals("gtceu") && id.getPath().equals("eye_of_harmony");
    }

    /** One native startup payment per admitted recipe. */
    public static GTRecipe cosmos(HarmonyMachine owner, RecipeLogic logic) {
        if (!owner.hasProxies()) return null;
        var access = (HarmonyMachineAccessor) owner;
        if (access.getOc() <= 0 || access.getUserid() == null) return null;
        var candidates = new ArrayList<GTRecipe>();
        var lock = (ILockRecipe) logic;
        if (lock.isLock() && lock.getLockRecipe() != null) {
            var recipe = lock.getLockRecipe();
            if (recipe.recipeType == GTLRecipeTypes.COSMOS_SIMULATION_RECIPES) candidates.add(recipe);
        } else {
            var iterator = GTLRecipeTypes.COSMOS_SIMULATION_RECIPES.getLookup().getRecipeIterator(owner,
                    recipe -> RecipeRunnerHelper.matchRecipe(owner, recipe)
                            && recipe.checkConditions(logic).isSuccess());
            // ADD enables exhaustive traversal automatically only for electric Mutable/Multiple
            // logic. Harmony is a NoEnergy controller, so opt this iterator into the same API.
            ((IAdditionalRecipeIterator) iterator).setUseDiveIngredientTreeFind(true);
            var distinct = new LinkedHashSet<GTRecipe>();
            while (iterator.hasNext()) distinct.add(iterator.next());
            candidates.addAll(distinct);
        }
        candidates.sort(Comparator.comparing(recipe -> recipe.id.toString()));
        if (lock.isLock() && lock.getLockRecipe() == null && !candidates.isEmpty()) {
            lock.setLockRecipe(candidates.get(0));
            candidates.subList(1, candidates.size()).clear();
        }
        // Split ADD 3.6.10's prepareAndConsumeRecipe: output space and wireless startup
        // must both be available before consuming the prepared input. Roll only once.
        int threads = ThreadHatches.add(owner, THREADS);
        var paid = new ArrayList<GTRecipe>(Math.min(threads, candidates.size()));
        long total = 0;
        for (var recipe : candidates) {
            if (paid.size() >= threads || access.getHydrogen() < STARTUP_GAS || access.getHelium() < STARTUP_GAS) break;
            if (!RecipeRunnerHelper.matchRecipeInput(owner, recipe) || !recipe.checkConditions(logic).isSuccess()) continue;
            var copy = ((IHarmonyMachineExtension) owner).applyCreateDataOutput(recipe);
            copy.duration = (int) (4800.0 / Math.pow(2.0, access.getOc()));
            long unitCost = access.invokeGetStartupEnergy();
            int limit = affordableParallel(access.getHydrogen(), access.getHelium(),
                    WirelessEnergyManager.getUserEU(access.getUserid()), unitCost);
            if (limit <= 0) continue;
            long parallel = IParallelLogic.getMaxParallel(owner, copy, limit);
            if (parallel <= 0) continue;
            // Check combined worst-case output space before a single chance roll. Reduce rather than
            // needlessly refusing a payable smaller batch.
            GTRecipe scaled = null;
            while (parallel > 0) {
                var candidate = RecipeCalculationHelper.INSTANCE.multipleRecipe(copy, parallel);
                var pending = new ArrayList<>(paid); pending.add(candidate);
                if (RecipeRunnerHelper.matchRecipeOutput(owner, merge(pending))) { scaled = candidate; break; }
                parallel--;
            }
            if (scaled == null) continue;
            var input = RecipeRunnerHelper.prepareRecipeInput(owner, scaled);
            if (input == null) continue;
            var rolled = IParallelLogic.getRecipeOutputChance(owner, scaled);
            paid.add(rolled);
            if (!RecipeRunnerHelper.matchRecipeOutput(owner, merge(paid)) || !pay(owner, access, input, rolled, parallel, unitCost)) {
                paid.remove(paid.size()-1);
                continue;
            }
            total += parallel;
        }
        if (paid.isEmpty()) return null;
        GTRecipe batch = merge(paid);
        batch.data.putInt(RECIPE_COUNT, paid.size());
        IGTRecipe.of(batch).setRealParallels(total);
        IGTRecipe.of(batch).setBatchProcessed(true);
        return batch;
    }

    // Keep two independent admissions and pay every actual parallel operation. Input-transfer failure refunds exactly.
    private static final long STARTUP_GAS = 1_024_000_000L;

    public static int affordableParallel(long hydrogen, long helium, BigInteger balance, long unitCost) {
        if (hydrogen < 0 || helium < 0 || unitCost < 0 || balance == null || balance.signum() < 0) return 0;
        long gas = Math.min(hydrogen / STARTUP_GAS, helium / STARTUP_GAS);
        int cap = (int)Math.min(PARALLEL, gas);
        return unitCost == 0 ? cap : balance.divide(BigInteger.valueOf(unitCost)).min(BigInteger.valueOf(cap)).intValueExact();
    }

    private static boolean pay(HarmonyMachine owner, HarmonyMachineAccessor access,
                               RecipeRunner.InputMatch input, GTRecipe rolled, long parallel, long unitCost) {
        var user = access.getUserid();
        if (parallel < 1 || parallel > affordableParallel(access.getHydrogen(), access.getHelium(),
                WirelessEnergyManager.getUserEU(user), unitCost)) return false;
        BigInteger cost = BigInteger.valueOf(unitCost).multiply(BigInteger.valueOf(parallel));
        long gas = Math.multiplyExact(STARTUP_GAS, parallel);
        var receipt = new GridFlow.Receipt();
        if (!receipt.pay(() -> WirelessEnergyManager.addEUToGlobalEnergyMap(user, cost.negate(), owner))) return false;
        if (!input.consume(rolled)) {
            receipt.refund(() -> WirelessEnergyManager.addEUToGlobalEnergyMap(user, cost, owner));
            return false;
        }
        access.setHydrogen(access.getHydrogen() - gas);
        access.setHelium(access.getHelium() - gas);
        return true;
    }

    private static GTRecipe merge(List<GTRecipe> recipes) {
        GTRecipe result = recipes.get(0).copy();
        result.data = result.data.copy();
        result.inputs.clear();
        result.outputs.clear();
        result.tickInputs.clear();
        result.tickOutputs.clear();
        result.conditions.clear();
        for (GTRecipe recipe : recipes) {
            append(result.outputs, recipe.outputs);
            append(result.tickInputs, recipe.tickInputs);
            append(result.tickOutputs, recipe.tickOutputs);
            result.conditions.addAll(recipe.conditions);
        }
        return result;
    }

    private static void append(Map<RecipeCapability<?>, List<Content>> target,
                               Map<RecipeCapability<?>, List<Content>> source) {
        source.forEach((capability, contents) -> target.computeIfAbsent(capability, ignored -> new ArrayList<>())
                .addAll(contents));
    }

    public static void appendDisplay(HarmonyMachine machine, List<Component> lines) {
        if (!enabled(machine) || !machine.isFormed()) return;
        lines.add(Component.translatable("gtl_enhancedcore.gui.harmony_add_threads", ThreadHatches.add(machine, THREADS)));
        lines.add(Component.translatable("gtl_enhancedcore.gui.harmony_add_parallel", PARALLEL));
        var logic = machine.getRecipeLogic();
        var recipe = logic.getLastRecipe();
        int active = recipe != null && !logic.isIdle() && !logic.isSuspend() ? recipe.data.getInt(RECIPE_COUNT) : 0;
        lines.add(Component.translatable("gtl_enhancedcore.gui.harmony_add_active", active));
        lines.add(Component.translatable("gtl_enhancedcore.gui.harmony_add_operations", active == 0 ? 0L : IGTRecipe.of(recipe).getRealParallels()));
    }
}

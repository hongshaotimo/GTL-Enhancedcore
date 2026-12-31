package com.gtl.enhancedcore.common.recipe;

import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;

import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.logic.*;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyPower;
import com.gtladd.gtladditions.api.machine.logic.MutableRecipesLogic;
import com.gtladd.gtladditions.utils.recipe.RecipeCalculationHelper;
import it.unimi.dsi.fastutil.objects.ObjectLongPair;
import java.math.BigInteger;
import java.util.*;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;
import org.gtlcore.gtlcore.api.recipe.IParallelLogic;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import org.gtlcore.gtlcore.common.machine.trait.MultipleRecipesLogic;
import org.gtlcore.gtlcore.api.machine.trait.ILockRecipe;

/** Shared-inventory fallback for machines that do not already have a multiple-recipe engine.
 * Admission is simulated as a union; setupRecipe alone withdraws inputs. Batches use the
 * original RecipeLogic's persistence, tick payment, callbacks and output retry state machine.
 */
public final class GalaxyRecipeBatch {
    public static final String MARKER = "gtle_galaxy_batch";
    public static final String OPERATIONS_TAG = "gtle_galaxy_operations";
    public static final String RECIPES_TAG = "gtle_galaxy_recipes";
    private static final ThreadLocal<Boolean> MODIFYING = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> INDEPENDENT = ThreadLocal.withInitial(() -> false);
    public static boolean modifying() { return MODIFYING.get(); }
    public static boolean preparingIndependent() { return INDEPENDENT.get(); }
    // Only active around fullModifyRecipe for a single lane of a local large fragment collector.
    // The ordinary native modifier still computes its actual IO, voltage limits and chance.
    private static final ThreadLocal<Integer> FRAGMENT_LIMIT = new ThreadLocal<>();
    public static int preparationLimit(int limit) {
        if (preparingIndependent()) return Math.min(1, limit);
        Integer lane = FRAGMENT_LIMIT.get();
        return lane == null ? limit : Math.min(limit,lane);
    }
    public static boolean localFragment(WorkableElectricMultiblockMachine machine) {
        return machine.getRecipeType() == org.gtlcore.gtlcore.common.data.GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION
                && machine.getDefinition().getId().equals(LARGE_FRAGMENT) && ThreadHatches.localBatch(machine);
    }
    private static final net.minecraft.resources.ResourceLocation LARGE_FRAGMENT =
            new net.minecraft.resources.ResourceLocation("gtceu","large_fragment_world_collection_machine");
    private record Candidate(GTRecipe recipe, long capacity) {}
    public record Prepared(GTRecipe origin, GTRecipe recipe, long capacity, GTRecipe chanceSource) {
        public Prepared(GTRecipe origin, GTRecipe recipe, long capacity) {
            this(origin, recipe, capacity, recipe);
        }
    }
    private GalaxyRecipeBatch() {}
    public static boolean applicable(RecipeLogic logic) {
        return !com.gtl.enhancedcore.common.recipe.iv.IvMachineScope.addConcurrent(logic)
                && !(logic instanceof MultipleRecipesLogic) && !(logic instanceof MutableRecipesLogic<?>)
                && !(logic instanceof com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic)
                && logic.getMachine() instanceof WorkableElectricMultiblockMachine m
                && (GalaxyLinks.active(m) || ThreadHatches.localBatch(m));
    }
    public static GTRecipe find(WorkableElectricMultiblockMachine machine, RecipeLogic logic, int rotation) {
        if (!machine.hasProxies() || !machine.isRecipeLogicAvailable()) return null;
        var candidates = candidates(machine, logic, rotation);
        int threads = GalaxyLinks.ordinaryThreads(machine);
        boolean local = ThreadHatches.localBatch(machine);
        if (local && (candidates.size() < 2 || ((ILockRecipe) (Object) logic).isLock())) return null;
        if (!local && candidates.size() > threads) candidates.subList(threads, candidates.size()).clear();
        var modified = new ArrayList<Candidate>();
        boolean previousModifying = MODIFYING.get();
        MODIFYING.set(true);
        try {
            if (local) return threadBatch(machine, logic, candidates, threads);
            for (var origin : candidates) {
                if (!origin.checkConditions(logic).isSuccess()) continue;
                GTRecipe copy = origin.copy(); copy.data = origin.data.copy();
                GTRecipe recipe = machine.fullModifyRecipe(copy, new OCParams(), new OCResult());
                long capacity = recipe == null ? 1 : Math.max(1, IGTRecipe.of(recipe).getRealParallels());
                recipe = RecipeBatchPreparation.apply(machine, origin, recipe);
                if (recipe != null && mergeable(recipe) && recipe.checkConditions(logic).isSuccess())
                    modified.add(new Candidate(recipe, capacity));
            }
        } finally { if (previousModifying) MODIFYING.set(true); else MODIFYING.remove(); }
        return allocate(machine, logic, modified);
    }
    /**
     * Ordinary controllers lack ADD's wireless/parallel machine interfaces. Use ADD's greedy
     * allocator with one independently modified recipe per lane. The callback only reserves
     * materials in the proposed union. GTCEu setupRecipe pays once, after the final admission.
     */
    private static GTRecipe threadBatch(WorkableElectricMultiblockMachine machine, RecipeLogic logic,
                                        List<GTRecipe> candidates, int threads) {
        if (localFragment(machine)) return fragmentLanes(machine,logic,candidates,threads);
        var reserved = new ArrayList<GTRecipe>();
        var parallel = RecipeCalculationHelper.INSTANCE.calculateParallelsWithGreedyAllocation(
                candidates, threads, (origin, remaining) -> {
                    if (!origin.checkConditions(logic).isSuccess()
                            || !RecipeRunnerHelper.matchRecipeInputNocache(machine, origin)
                            || !RecipeRunnerHelper.matchRecipeOutput(machine, origin)) return null;
                    var copy = origin.copy();
                    copy.data = origin.data.copy();
                    var recipe = RecipeBatchPreparation.apply(machine, origin,
                            machine.fullModifyRecipe(copy, new OCParams(), new OCResult()));
                    if (recipe == null || !mergeable(recipe) || !recipe.checkConditions(logic).isSuccess()) return null;
                    reserved.add(recipe);
                    if (fits(machine, logic, reserved)) return ObjectLongPair.of(recipe, 1L);
                    reserved.removeLast();
                    return null;
                });
        if (parallel == null || parallel.getProcessedRecipeList().size() < 2) return null;
        return build(machine, parallel.getProcessedRecipeList(), true);
    }

    private static GTRecipe fragmentLane(WorkableElectricMultiblockMachine m, RecipeLogic logic, GTRecipe origin, int max) {
        Integer previous = FRAGMENT_LIMIT.get();
        FRAGMENT_LIMIT.set(max);
        try {
            GTRecipe copy=origin.copy(); copy.data=origin.data.copy();
            GTRecipe r=RecipeBatchPreparation.apply(m,origin,m.fullModifyRecipe(copy,new OCParams(),new OCResult()));
            return r != null && mergeable(r) && r.checkConditions(logic).isSuccess() ? r : null;
        } finally { if(previous==null) FRAGMENT_LIMIT.remove(); else FRAGMENT_LIMIT.set(previous); }
    }
    private static GTRecipe fragmentLanes(WorkableElectricMultiblockMachine m, RecipeLogic logic, List<GTRecipe> available, int threads) {
        // A route that would run by itself must not reserve ALL shared drill heads before
        // the other fragment has had a chance to reserve a single native operation.
        WorldFragmentRecipes.prioritizeDrills(m,available);
        var origins=new ArrayList<GTRecipe>(); var reserved=new ArrayList<GTRecipe>();
        for (var source:available) {
            if (origins.size()>=threads) break;
            if (!source.checkConditions(logic).isSuccess() || WorldFragmentRecipes.yieldLargePlain(m,source)
                    || !RecipeRunnerHelper.matchRecipeInputNocache(m,source)
                    || !RecipeRunnerHelper.matchRecipeOutput(m,source)) continue;
            var r=fragmentLane(m,logic,source,1);
            if(r==null)continue;
            reserved.add(r);
            if(fits(m,logic,reserved)) origins.add(source); else reserved.removeLast();
        }
        if(origins.size()<2)return null;
        // First raise the common share, then reuse spare stock/output space on individual
        // routes. The native collector caps each invocation at 64, including single-route fallback.
        var common=new ArrayList<>(reserved);
        BoundedRecipeAdmission.maximum(64, n->{
            var next=new ArrayList<GTRecipe>();
            for(var source:origins){
                var r=fragmentLane(m,logic,source,(int)n);if(r==null)return false;next.add(r);
            }
            if(!fits(m,logic,next))return false;
            common.clear();common.addAll(next);return true;
        });
        for(int i=0;i<origins.size();i++) {
            final int lane=i;
            BoundedRecipeAdmission.maximum(64, n->{
                var r=fragmentLane(m,logic,origins.get(lane),(int)n);if(r==null)return false;
                if(IGTRecipe.of(r).getRealParallels()<=IGTRecipe.of(common.get(lane)).getRealParallels())return true;
                var trial=new ArrayList<>(common);trial.set(lane,r);
                if(!fits(m,logic,trial))return false;common.set(lane,r);return true;
            });
        }
        return build(m,common,true);
    }
    private static ArrayList<GTRecipe> candidates(WorkableElectricMultiblockMachine machine, RecipeLogic logic, int rotation) {
        var origins = new LinkedHashSet<GTRecipe>();
        var lock = (ILockRecipe)(Object)logic;
        if (lock.isLock() && lock.getLockRecipe() != null) origins.add(lock.getLockRecipe());
        else {
            var iterator = machine.getRecipeType().getLookup().getRecipeIterator(machine, recipe -> true);
            ((org.gtlcore.gtlcore.api.recipe.IAdditionalRecipeIterator)iterator).setUseDiveIngredientTreeFind(true);
            while (iterator.hasNext()) {
                var origin = iterator.next();
                if (origin != null) origins.add(origin);
            }
            for (var runner : machine.getRecipeType().getCustomRecipeLogicRunners()) {
                var origin = runner.createCustomRecipe(machine);
                if (origin != null) origins.add(origin);
            }
        }
        var candidates = new ArrayList<>(origins);
        candidates.sort(Comparator.comparing(recipe -> recipe.id.toString()));
        if (!candidates.isEmpty()) Collections.rotate(candidates, -Math.floorMod(rotation, candidates.size()));
        return candidates;
    }
    /** Independent ordinary jobs retain their own metadata, duration and frozen output. */
    public static List<Prepared> prepareIndependent(WorkableElectricMultiblockMachine machine, RecipeLogic logic,
            int rotation, Set<net.minecraft.resources.ResourceLocation> running, long reservedCapacity,
            int slots, BigInteger reservedPower) {
        if (slots <= 0 || !machine.hasProxies() || !GalaxyLinks.crossRecipeEnabledByConnection(machine)) return List.of();
        long remaining = Math.max(0, capacity(machine) - reservedCapacity);
        var admitted = new ArrayList<Prepared>();
        boolean previousModifying = MODIFYING.get();
        MODIFYING.set(true);
        INDEPENDENT.set(true);
        try {
            for (var origin : candidates(machine, logic, rotation)) {
                if (admitted.size() >= slots) break;
                if (running.contains(origin.id)) continue;
                if (!origin.checkConditions(logic).isSuccess()
                        || !GalaxyNativeRecipePreparation.allowed(logic, origin)) continue;
                GTRecipe copy = origin.copy(); copy.data = origin.data.copy();
                boolean nativeBatch = GalaxyNativeRecipePreparation.supports(logic);
                GTRecipe recipe = nativeBatch ? GalaxyNativeRecipePreparation.prepare(logic, copy)
                        : machine.fullModifyRecipe(copy, new OCParams(), new OCResult());
                long occupied = recipe == null ? 1 : Math.max(1, IGTRecipe.of(recipe).getRealParallels());
                if (!nativeBatch) recipe = RecipeBatchPreparation.apply(machine, origin, recipe);
                if (recipe == null || !mergeable(recipe) || recipe.data.getBoolean("duration_is_total_cwu")
                        || occupied > remaining || !recipe.checkConditions(logic).isSuccess()) continue;
                var candidate = new Prepared(origin, recipe, occupied);
                var proposed = new ArrayList<>(admitted); proposed.add(candidate);
                if (!fitsIndependent(machine, proposed, reservedPower)) continue;
                admitted.add(candidate); remaining -= occupied;
            }
            // Reserve a runnable group for each recipe before distributing the remaining stock.
            for (int index = 0; index < admitted.size(); index++) {
                final int position = index;
                Prepared candidate = admitted.get(index);
                long maximum = Math.min(Long.MAX_VALUE / Math.max(1, IGTRecipe.of(candidate.recipe()).getRealParallels()),
                        1 + remaining / candidate.capacity());
                long multiplier = BoundedRecipeAdmission.maximum(Math.max(1, maximum), n -> {
                    try {
                        var proposed = new ArrayList<>(admitted);
                        proposed.set(position, new Prepared(candidate.origin(), scale(candidate.recipe(), n),
                                Math.multiplyExact(candidate.capacity(), n)));
                        return fitsIndependent(machine, proposed, reservedPower);
                    } catch (ArithmeticException overflow) { return false; }
                });
                if (multiplier > 1) {
                    long occupied = Math.multiplyExact(candidate.capacity(), multiplier);
                    admitted.set(index, new Prepared(candidate.origin(), scale(candidate.recipe(), multiplier), occupied));
                    remaining -= occupied - candidate.capacity();
                }
            }
            var prepared = new ArrayList<Prepared>();
            for (var candidate : admitted) {
                GTRecipe recipe = build(machine, List.of(candidate.recipe()), false,
                        GalaxyNativeRecipePreparation.supports(logic) ? candidate.recipe().duration
                                : GalaxyNativeRecipePreparation.minimumDuration(candidate.recipe()));
                if (recipe != null) prepared.add(new Prepared(candidate.origin(), recipe, candidate.capacity(), candidate.recipe()));
            }
            return prepared;
        } finally {
            INDEPENDENT.remove();
            if (previousModifying) MODIFYING.set(true); else MODIFYING.remove();
        }
    }
    /** Roll only the candidate about to pay inputs, retaining the source's original chance multiplier. */
    public static GTRecipe settleIndependent(WorkableElectricMultiblockMachine machine, RecipeLogic logic, Prepared candidate) {
        GTRecipe source = candidate.chanceSource();
        return build(machine, List.of(source), true, GalaxyNativeRecipePreparation.supports(logic)
                ? source.duration : GalaxyNativeRecipePreparation.minimumDuration(source));
    }
    public static long capacity(WorkableElectricMultiblockMachine machine) {
        if (GalaxyNativeRecipePreparation.supports(machine.getRecipeLogic()))
            return GalaxyLinks.unlimited(machine) ? (long)Integer.MAX_VALUE * Integer.MAX_VALUE
                    : (long)((org.gtlcore.gtlcore.api.machine.multiblock.ParallelMachine)machine).getMaxParallel()
                            * GalaxyIndependentRecipeEngine.threads(machine.getRecipeLogic());
        return GalaxyLinks.unlimited(machine) ? (long)Integer.MAX_VALUE * Integer.MAX_VALUE
                : (long)com.gtl.enhancedcore.common.recipe.iv.IvMachineScope.parallel(machine) * GalaxyLinks.ordinaryThreads(machine);
    }
    private static boolean fitsIndependent(WorkableElectricMultiblockMachine machine, List<Prepared> candidates,
            BigInteger reservedPower) {
        GTRecipe union = candidates.getFirst().recipe().copy();
        union.data = union.data.copy();
        union.inputs.clear(); union.outputs.clear(); union.tickInputs.clear(); union.tickOutputs.clear();
        var inputs = new RecipeInputAdmission();
        BigInteger power = reservedPower;
        for (var candidate : candidates) {
            GTRecipe recipe = candidate.recipe();
            power = power.add(GalaxyPower.eut(recipe));
            inputs.include(machine, recipe, false);
            append(union.outputs, recipe.outputs, false);
            append(union.tickInputs, recipe.tickInputs, true);
            append(union.tickOutputs, recipe.tickOutputs, false);
        }
        inputs.writeTo(union.inputs);
        return power.compareTo(GalaxyPower.availablePower(machine)) <= 0 && FactoryRecipeSafety.valid(union)
                && union.matchTickRecipe(machine).isSuccess()
                && RecipeRunnerHelper.matchRecipeInputNocache(machine, union)
                && RecipeRunnerHelper.matchRecipeOutput(machine, union);
    }
    /** Also covers custom searches which override findAndHandleRecipe and call setup directly. */
    public static GTRecipe expand(RecipeLogic logic, GTRecipe recipe) {
        if (recipe.data.getBoolean(MARKER) || !applicable(logic) || !mergeable(recipe)) return recipe;
        // Custom setup callers already selected and possibly paid for one particular recipe.
        // A local hatch only joins sources from the regular search, never these direct calls.
        if (!GalaxyLinks.active((WorkableElectricMultiblockMachine) logic.getMachine())) return recipe;
        var machine = (WorkableElectricMultiblockMachine)logic.getMachine();
        long capacity = Math.max(1, IGTRecipe.of(recipe).getRealParallels());
        GTRecipe copy = recipe.copy(); copy.data = recipe.data.copy();
        org.gtlcore.gtlcore.api.recipe.RecipeExtensionCopier.copy(recipe, copy);
        GTRecipe prepared = RecipeBatchPreparation.apply(machine, null, copy);
        if (prepared == null) return recipe;
        GTRecipe expanded = allocate(machine, logic, List.of(new Candidate(prepared, capacity)));
        return expanded == null ? recipe : expanded;
    }
    private static boolean mergeable(GTRecipe recipe) {
        return RecipeHelper.getInputEUt(recipe) >= 0;
    }
    private static GTRecipe allocate(WorkableElectricMultiblockMachine machine, RecipeLogic logic, List<Candidate> candidates) {
        var admitted = new ArrayList<GTRecipe>();
        var selected = new ArrayList<GTRecipe>();
        var capacities = new ArrayList<Long>();
        long budget = GalaxyLinks.unlimited(machine) ? (long)Integer.MAX_VALUE * Integer.MAX_VALUE
                : (long)com.gtl.enhancedcore.common.recipe.iv.IvMachineScope.parallel(machine)
                        * GalaxyLinks.ordinaryThreads(machine);
        long used = 0;
        // Reserve one of every compatible recipe before any candidate can consume shared stock.
        for (Candidate candidate : candidates) {
            GTRecipe recipe = candidate.recipe();
            if (candidate.capacity() > budget - used) continue;
            var proposed = new ArrayList<>(admitted); proposed.add(recipe);
            if (fits(machine, logic, proposed)) {
                admitted.add(recipe); selected.add(recipe); capacities.add(candidate.capacity()); used += candidate.capacity();
            }
        }
        for (int i = 0; i < admitted.size(); i++) {
            final int index = i;
            GTRecipe recipe = selected.get(i);
            long max = Math.max(1, Long.MAX_VALUE / Math.max(1, IGTRecipe.of(recipe).getRealParallels()));
            max = Math.min(max, 1 + (budget - used) / capacities.get(i));
            long parallel = BoundedRecipeAdmission.maximum(max, n -> {
                var proposed = new ArrayList<>(admitted);
                try {
                    proposed.set(index, scale(recipe, n));
                    return fits(machine, logic, proposed);
                } catch (ArithmeticException overflow) { return false; }
            });
            if (parallel > 1) {
                admitted.set(i, scale(recipe, parallel));
                used += capacities.get(i) * (parallel - 1);
            }
        }
        return admitted.isEmpty() ? null : build(machine, admitted, true);
    }
    private static GTRecipe scale(GTRecipe recipe, long parallel) {
        for (var contents : List.of(recipe.inputs, recipe.outputs, recipe.tickInputs, recipe.tickOutputs)) {
            for (var content : contents.getOrDefault(ItemRecipeCapability.CAP, List.of())) {
                if (content.chance > 0) Math.multiplyExact(
                        com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs.itemAmount(
                                ItemRecipeCapability.CAP.of(content.content)), parallel);
            }
            for (var content : contents.getOrDefault(FluidRecipeCapability.CAP, List.of()))
                if (content.chance > 0) Math.multiplyExact(FluidRecipeCapability.CAP.of(content.content).getAmount(), parallel);
        }
        GTRecipe copy = recipe.copy();
        copy.data = recipe.data.copy();
        BigInteger energy = GalaxyPower.eut(recipe).multiply(BigInteger.valueOf(parallel));
        copy.tickInputs.remove(EURecipeCapability.CAP);
        org.gtlcore.gtlcore.api.recipe.RecipeExtensionCopier.copy(recipe, copy);
        GTRecipe scaled=RecipeCalculationHelper.INSTANCE.multipleRecipe(copy,parallel);
        scaled.data = copy.data.copy();
        scaled.data.putString(GalaxyPower.EU_TAG, energy.toString());
        if (recipe.data.contains(GalaxyPower.LEFT_TAG))
            scaled.data.putString(GalaxyPower.LEFT_TAG,
                    new BigInteger(recipe.data.getString(GalaxyPower.LEFT_TAG)).multiply(BigInteger.valueOf(parallel)).toString());
        if (recipe.data.contains(GalaxyNativeRecipePreparation.EXACT_ENERGY_TAG)) {
            var exactEnergy = new java.math.BigDecimal(recipe.data.getString(GalaxyNativeRecipePreparation.EXACT_ENERGY_TAG))
                    .multiply(java.math.BigDecimal.valueOf(parallel));
            BigInteger total = exactEnergy.toBigInteger();
            BigInteger ticks = BigInteger.valueOf(recipe.duration);
            scaled.data.putString(GalaxyNativeRecipePreparation.EXACT_ENERGY_TAG, exactEnergy.toPlainString());
            scaled.data.putString(GalaxyPower.LEFT_TAG, total.toString());
            scaled.data.putString(GalaxyPower.EU_TAG, total.add(ticks.subtract(BigInteger.ONE)).divide(ticks).toString());
        }
        // ADD's helper replaces realParallels with its multiplier. This input already
        // contains native parallel/subtick/time-window cycles; chance rolls need all of them.
        IGTRecipe.of(scaled).setRealParallels(Math.multiplyExact(
                Math.max(1, IGTRecipe.of(recipe).getRealParallels()), parallel));
        if(recipe.data.getBoolean("duration_is_total_cwu")) {
            scaled.data=recipe.data.copy();
            scaled.data.putString(GalaxyPower.EU_TAG, energy.toString());
            scaled.data.putLong(org.gtlcore.gtlcore.api.machine.computation.ComputationAmounts.TOTAL_CWU,
                    Math.multiplyExact(org.gtlcore.gtlcore.api.machine.computation.ComputationAmounts.total(recipe),parallel));
        }
        return scaled;
    }
    private static boolean fits(WorkableElectricMultiblockMachine machine, RecipeLogic logic, List<GTRecipe> proposed) {
        try {
            GTRecipe batch = build(machine, proposed, false);
            return batch != null && FactoryRecipeSafety.valid(batch)
                    && batch.checkConditions(logic).isSuccess() && batch.matchTickRecipe(machine).isSuccess()
                    && RecipeRunnerHelper.matchRecipeInputNocache(machine, batch)
                    && RecipeRunnerHelper.matchRecipeOutput(machine, batch);
        } catch (ArithmeticException overflow) { return false; }
    }
    private static GTRecipe build(WorkableElectricMultiblockMachine machine, List<GTRecipe> recipes, boolean settle) {
        return build(machine, recipes, settle, Integer.MAX_VALUE);
    }
    private static GTRecipe build(WorkableElectricMultiblockMachine machine, List<GTRecipe> recipes, boolean settle,
            int minimumTicks) {
        GTRecipe first = recipes.getFirst();
        GTRecipe combined = first.copy();
        combined.data = first.data.copy(); // GTCEu copy() shares data with its source recipe.
        combined.inputs.clear(); combined.outputs.clear();
        combined.tickInputs.clear(); combined.tickOutputs.clear();
        combined.conditions.clear();
        var inputs = new RecipeInputAdmission();
        BigInteger energy = BigInteger.ZERO;
        int ticks = 1;
        long operations = 0;
        boolean local = ThreadHatches.localBatch(machine);
        var firstData = first.data.copy();
        firstData.remove(GalaxyPower.EU_TAG);
        // Local candidates already passed their own voltage and overclock checks.
        // The combined recipe should report the highest required source tier.
        if (local) firstData.remove("euTier");
        // The blast table's minimum heat was tested by each lane's own full modifier.
        // Different feasible minima can coexist: retain the stricter one (and its NBT width).
        boolean localBlastHeat = local && machine.getRecipeType() ==
                com.gregtechceu.gtceu.common.data.GTRecipeTypes.BLAST_RECIPES
                && firstData.contains("ebf_temp", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC);
        if (localBlastHeat) firstData.remove("ebf_temp");
        boolean tickProducer=recipes.stream().anyMatch(recipe->!recipe.tickOutputs.isEmpty());
        for (GTRecipe recipe : recipes) {
            // Ingredient actions address their own recipe inputs; a union cannot
            // safely execute just the first recipe's actions for every source.
            if (recipes.size() > 1 && !recipe.ingredientActions.isEmpty()) return null;
            // Keep machine-specific data on the batch; conflicting metadata cannot be merged.
            var recipeData = recipe.data.copy();
            recipeData.remove(GalaxyPower.EU_TAG);
            if (local && recipeData.contains("euTier")) {
                combined.data.putInt("euTier", Math.max(combined.data.getInt("euTier"), recipeData.getInt("euTier")));
                recipeData.remove("euTier");
            }
            if (localBlastHeat) {
                if (!recipeData.contains("ebf_temp", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)) return null;
                if (recipeData.getInt("ebf_temp") > combined.data.getInt("ebf_temp"))
                    combined.data.put("ebf_temp", recipeData.get("ebf_temp").copy());
                recipeData.remove("ebf_temp");
            }
            if (!firstData.equals(recipeData)) return null;
            if (recipes.size()>1 && recipe.data.getBoolean("duration_is_total_cwu")) return null;
            // A per-tick producer must keep its exact run length; unequal durations
            // cannot be collapsed without changing the quantity produced each tick.
            if (tickProducer && recipe.duration!=first.duration) return null;
            inputs.include(machine, recipe, settle);
            append(combined.outputs, (settle ? IParallelLogic.getRecipeOutputChance(machine, recipe) : recipe).outputs, false);
            append(combined.tickInputs, recipe.tickInputs, true);
            append(combined.tickOutputs, recipe.tickOutputs, false);
            combined.conditions.addAll(recipe.conditions);
            ticks = Math.max(ticks, recipe.duration);
            energy = energy.add(recipe.data.contains(GalaxyPower.LEFT_TAG)
                    ? new BigInteger(recipe.data.getString(GalaxyPower.LEFT_TAG))
                    : GalaxyPower.eut(recipe).multiply(BigInteger.valueOf(recipe.duration)));
            operations = Math.addExact(operations, Math.max(1, IGTRecipe.of(recipe).getRealParallels()));
        }
        inputs.writeTo(combined.inputs);
        // Preserve total EU and account for real input power. Additional parallel work extends
        // duration when power is finite, just as ADD's ordinary multi-recipe batching does.
        BigInteger power = local ? BigInteger.valueOf(machine.getOverclockVoltage()) : GalaxyPower.availablePower(machine);
        if (energy.signum() == 0) power = power.max(BigInteger.ONE);
        if (power.signum() <= 0) return null;
        // Independent ordinary candidates have already passed their native modifiers.
        // Pure EU work can spend that same total energy over the native batch window;
        // tick-producing and research recipes retain their original duration.
        var plan = GalaxyBatchAccounting.plan(energy, Math.min(ticks, minimumTicks), power);
        if (plan == null) return null;
        if (tickProducer && plan.duration()!=ticks) return null;
        combined.duration = plan.duration();
        if (local) {
            // Every ordinary tick is paid by the machine's own EU handlers. Never mark
            // these batches for stellar payment, even if a network appears mid-batch.
            if (energy.signum() > 0) combined.tickInputs.put(EURecipeCapability.CAP,
                    List.of(new Content(plan.eut().longValueExact(), 10000, 10000, 0, null, null)));
        } else {
            combined.data.putString(GalaxyPower.EU_TAG, plan.eut().toString());
            combined.data.putString(GalaxyPower.LEFT_TAG, energy.toString());
        }
        combined.data.putBoolean(MARKER, true);
        combined.data.putLong(OPERATIONS_TAG, operations);
        combined.data.putLong(RECIPES_TAG, recipes.size());
        IGTRecipe.of(combined).setHasTick(energy.signum() > 0 || !combined.tickInputs.isEmpty() || !combined.tickOutputs.isEmpty());
        IGTRecipe.of(combined).setRealParallels(1); // Each source's chance multiplier was encoded when scaled.
        IGTRecipe.of(combined).setBatchProcessed(true); // Do not apply GTLCore time-window batching again at input payment.
        return combined;
    }
    private static void append(Map<RecipeCapability<?>, List<Content>> target,
                               Map<RecipeCapability<?>, List<Content>> source, boolean omitEU) {
        source.forEach((cap, values) -> {
            if (!omitEU || cap != EURecipeCapability.CAP)
                target.computeIfAbsent(cap, ignored -> new ArrayList<>()).addAll(values);
        });
    }
}

package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.FillData.Reason;
import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gtl.enhancedcore.common.item.PatternGeneratorRecipes;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.mixin.gtlcore.PatternCutBufferAccess;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ExoticChemicalComplex;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.data.GTLItems;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.trait.MultipleRecipesLogic;

/** A single base operation. Nothing from the source pattern's NBT or multiplier is copied. */
final class FillRecipe {
    record Check(Reason reason, AEKey missing, long amount, int unmet) {
        Check(Reason reason) { this(reason, null, 0, Integer.MAX_VALUE); }
        boolean betterThan(Check other) {
            if (reason == Reason.OK) return other.reason != Reason.OK;
            if (other.reason == Reason.OK) return false;
            if (other.reason == Reason.RESERVED) return reason != Reason.RESERVED;
            return unmet < other.unmet || unmet == other.unmet && missing != null
                    && missing.equals(other.missing) && amount < other.amount;
        }
    }
    static final Check OK = new Check(Reason.OK);

    /** An existing route may still bill physical catalysts to AE. Never mark it as a safe newly deployed recipe. */
    static Reason existing(ReviewScanner.Entry entry) {
        var recipe = entry.finding().current();
        if (entry.finding().catalysts() == 0) return Reason.EXISTS;
        var p = PatternRead.read(entry.source(), entry.slot(), entry.source().inventory().getStackInSlot(entry.slot()));
        long base = IvRecipeInputs.outputs(recipe.outputs).getOrDefault(p.primary, 0L);
        if (base <= 0 || p.amount() % base != 0) return Reason.SOURCE;
        var payment = new LinkedHashMap<>(p.inputs);
        var conditions = p.conditions();
        for (var key : p.inputs.keySet()) if (IvBuffers.isCircuit(key)) {
            payment.remove(key);
            conditions.put(key, 1L);
        }
        var used = IvRecipeInputs.plan(recipe, payment, conditions, p.amount() / base);
        return payment.equals(used) ? Reason.EXISTS : Reason.EXTRA_INPUT;
    }

    /** Provider-visible identity after the buffer has stripped the programmed circuit. */
    record Published(Map<AEKey, Long> inputs, Map<AEKey, Long> outputs, AEKey primary) {
        static Published read(IPatternDetails pattern) {
            var in = new LinkedHashMap<AEKey, Long>();
            var out = new LinkedHashMap<AEKey, Long>();
            for (var ingredient : pattern.getInputs()) {
                var options = ingredient.getPossibleInputs();
                if (options.length != 1 || options[0] == null) return null;
                in.merge(options[0].what(), Math.multiplyExact(options[0].amount(), ingredient.getMultiplier()), Math::addExact);
            }
            for (var product : pattern.getOutputs()) out.merge(product.what(), product.amount(), Math::addExact);
            return new Published(in, out, pattern.getPrimaryOutput().what());
        }
    }

    final GTRecipe recipe;
    final PatternGeneratorRecipes.Entry encoding;
    final List<RecipeReview.Line> fixed;
    final Published published;
    final AEKey program;
    final int circuit;
    final long amount;
    private final ReviewIndex index;
    private final RecipeReview parsed;
    private final boolean unsafe;

    FillRecipe(ReviewIndex index, GTRecipe recipe, AEKey primary) {
        this.index = index;
        this.recipe = recipe;
        parsed = index.parse(recipe);
        fixed = parsed.fixed();
        encoding = PatternGeneratorRecipes.describe(recipe);
        Map<AEKey, Long> inputs = new LinkedHashMap<>(), outputs = new LinkedHashMap<>();
        boolean invalid = false;
        AEKey configured = null;
        for (var input : PatternGeneratorRecipes.bufferInputs(encoding)) {
            if (IvBuffers.isCircuit(input.what())) {
                if (configured != null || input.amount() != 1) invalid = true;
                configured = input.what();
            } else {
                if (input.what() instanceof AEItemKey item && GTLItems.VIRTUAL_INGREDIENT.isIn(item.toStack())) invalid = true;
                inputs.merge(input.what(), input.amount(), Math::addExact);
            }
        }
        for (var out : encoding.encodedOutputs()) outputs.merge(out.what(), out.amount(), Math::addExact);
        published = new Published(inputs, outputs, primary);
        amount = outputs.getOrDefault(primary, 0L);
        program = configured;
        circuit = program == null ? -1 : IntCircuitBehaviour.getCircuitConfiguration(((AEItemKey) program).toStack());
        unsafe = invalid || program != null && (circuit < 0 || circuit > 32 || !program.equals(AEItemKey.of(IntCircuitBehaviour.stack(circuit))));
    }

    Reason eligible(ServerPlayer player, WorkableMultiblockMachine host, MEPatternBufferPartMachine buffer) {
        return eligible(player.server, host, buffer);
    }

    Reason eligible(net.minecraft.server.MinecraftServer server, WorkableMultiblockMachine host, MEPatternBufferPartMachine buffer) {
        if (parsed.uncertain()) return Reason.CHANCE;
        if (unsafe || parsed.unsupported() || parsed.consumesCircuit() || published.inputs.isEmpty()
                || amount <= 0 || !recipe.ingredientActions.isEmpty() || !recipe.tickOutputs.isEmpty()
                || recipe.tickInputs.keySet().stream().anyMatch(c -> c != EURecipeCapability.CAP)
                || server.getRecipeManager().byKey(recipe.id).orElse(null) != recipe
                || !index.complete(recipe.recipeType.registryName)) return Reason.SPECIAL;
        if (!encoding.encodedOutputs().getFirst().what().equals(published.primary)
                || encoding.encodedOutputs().size() > 1 && !((PatternCutBufferAccess)buffer).enhancedcore$keepByProduct())
            return Reason.BYPRODUCT;
        if (!Collections.disjoint(published.inputs.keySet(), published.outputs.keySet())) return Reason.CYCLE;
        if (IvBuffers.isolated(buffer)) {
            if (host instanceof ExoticChemicalComplex unit && unit.getUnitRecipeType(buffer) != recipe.recipeType
                    || Arrays.stream(host.getDefinition().getRecipeTypes()).noneMatch(t -> t == recipe.recipeType))
                return Reason.MODE;
        } else if (host.getRecipeType() != recipe.recipeType) return Reason.MODE;
        long demand = RecipeHelper.getInputEUt(recipe);
        if (demand > 0 && host instanceof WorkableElectricMultiblockMachine electric
                && electric.getOverclockVoltage() < demand) return Reason.VOLTAGE;
        var logic = host.getRecipeLogic();
        if (!recipe.conditions.isEmpty() && !recipe.checkConditions(logic).isSuccess()) return Reason.SPECIAL;
        if (logic instanceof MultipleRecipesLogic multiple && multiple.getDataCheck() != null
                && !multiple.getDataCheck().test(recipe.data, host)) return Reason.SPECIAL;
        return Reason.OK;
    }

    /** Resolve only installed conditions. Embedding a number configures the buffer's native slot cache. */
    Check check(PatternRead supplies, boolean isolated) {
        Map<AEKey, Long> stock = supplies.conditions();
        for (var key : stock.keySet())
            if (IvBuffers.isCircuit(key) && !key.equals(program)) return new Check(Reason.CIRCUIT, key, 1, Integer.MAX_VALUE);
        for (var key : supplies.local.keySet())
            if (!IvBuffers.isCircuit(key) && fixed.stream().noneMatch(line -> line.accepts().test(key)))
                return new Check(Reason.RESERVED);
        if (program != null) stock.put(program, 1L);
        // Verify the fixed pool independently, even when a consumed ingredient matches the same key.
        var available = new ArrayList<LongAllocation.Supply<AEKey>>();
        stock.forEach((key, n) -> available.add(new LongAllocation.Supply<>(key, n, false)));
        var needs = new ArrayList<LongAllocation.Need<AEKey>>();
        AEKey first = null;
        long shortage = 0;
        int unmet = 0;
        for (var line : fixed) {
            needs.add(new LongAllocation.Need<>(line.accepts(), line.amount(), false));
            long missing = line.amount();
            for (var e : stock.entrySet()) if (line.accepts().test(e.getKey()))
                missing -= Math.min(missing, e.getValue());
            if (missing > 0 && ++unmet == 1) { first = line.key(); shortage = missing; }
        }
        if (first != null) return new Check(Reason.MISSING, first, shortage, unmet);
        if (!needs.isEmpty() && LongAllocation.plan(available, needs) == null) return new Check(Reason.MISSING);
        var actual = IvRecipeInputs.plan(recipe, published.inputs, stock, 1);
        if (!published.inputs.equals(actual)) return new Check(Reason.SPECIAL);
        // A recipe-type tag is not a recipe id. Check other routes admitted by the same inputs.
        for (var other : index.producing(published.primary)) {
            if (other == recipe || other.recipeType != recipe.recipeType) continue;
            RecipeReview alt = index.parse(other);
            if (alt.unsupported()) continue;
            if (isolated) {
                if (IvRecipeInputs.patternOperations(other, published.inputs, stock, published.outputs) > 0)
                    return new Check(Reason.AMBIGUOUS);
            } else if (published.inputs.equals(IvRecipeInputs.plan(other, published.inputs, stock, 1))
                    && IvRecipeInputs.outputs(other.outputs).keySet().containsAll(published.outputs.keySet()))
                return new Check(Reason.AMBIGUOUS);
        }
        return OK;
    }

    /** Encoding is repeated at commit against the live recipe manager. Decode the result before writing. */
    ItemStack encode(ServerPlayer player, ReviewAccess.Source dest, int slot) {
        ItemStack result = PatternGeneratorRecipes.encodeForBuffer(encoding, player);
        if (result.isEmpty() || result.getCount() != 1) return ItemStack.EMPTY;
        PatternRead read = PatternRead.read(dest, slot, result);
        var expectedInputs = new LinkedHashMap<>(published.inputs);
        if (program != null) expectedInputs.put(program, 1L);
        if (read.broken || !read.processing || read.special || !read.virtual.isEmpty()
                || !read.types.equals(Set.of(recipe.recipeType.registryName))
                || !read.inputs.equals(expectedInputs) || !read.outputs.equals(published.outputs)
                || !published.primary.equals(read.primary)) return ItemStack.EMPTY;
        return result;
    }
}

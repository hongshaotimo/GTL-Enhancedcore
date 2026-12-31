package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import com.gtl.enhancedcore.common.recipe.iv.LongAllocation;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.world.item.crafting.Ingredient;

/** GT chance=0 on an input is a reusable requirement. Its amount is per setup, never per operation. */
final class RecipeReview {
    record Line(AEKey key, long amount, Section section, int chance, int max,
                        boolean alternatives, Predicate<AEKey> accepts) {
        boolean probability() { return section != Section.CATALYST && chance != max; }
        AEKey provided(Map<AEKey, Long> stock) {
            if (stock.containsKey(key)) return key;
            for (var k : stock.keySet()) if (accepts.test(k)) return k;
            return null;
        }
        Material material(PatternRead p) {
            AEKey display = key;
            Supply supply = Supply.NONE;
            if (section != Section.OUTPUT && p != null) {
                AEKey real = provided(p.inputs);
                if (real != null) display = real;
                if (section == Section.CATALYST) {
                    var sources = List.of(p.virtual, p.local, p.shared, p.inputs);
                    var origins = List.of(Supply.VIRTUAL, Supply.SLOT, Supply.SHARED, Supply.PATTERN);
                    supply = Supply.CHECK;
                    for (int i = 0; i < sources.size(); i++) {
                        var source = sources.get(i);
                        AEKey match = provided(source);
                        if (match == null) continue;
                        display = match;
                        if (source.get(match) >= amount) {
                            supply = source == p.local && p.virtualInSlot.contains(match) ? Supply.SLOT_VIRTUAL : origins.get(i);
                            break;
                        }
                    }
                    if (supply == Supply.CHECK) {
                        var all = p.conditions();
                        p.inputs.forEach((k, v) -> PatternRead.add(all, k, v));
                        long missing = amount;
                        for (var e : all.entrySet()) if (accepts.test(e.getKey()))
                            missing -= Math.min(missing, e.getValue());
                        if (missing == 0) supply = Supply.COMBINED;
                    }
                }
            }
            return new Material(PatternRead.icon(display), amount, section, supply, chance, max, alternatives);
        }
    }

    final GTRecipe recipe;
    private final List<Line> lines = new ArrayList<>();
    private final Map<AEKey, Long> yields = new LinkedHashMap<>();
    private boolean special, chance;

    RecipeReview(GTRecipe recipe) {
        this.recipe = recipe;
        special = recipe.inputs.keySet().stream().anyMatch(c -> c != ItemRecipeCapability.CAP && c != FluidRecipeCapability.CAP)
                || recipe.outputs.keySet().stream().anyMatch(c -> c != ItemRecipeCapability.CAP && c != FluidRecipeCapability.CAP)
                || recipe.tickInputs.containsKey(ItemRecipeCapability.CAP) || recipe.tickInputs.containsKey(FluidRecipeCapability.CAP)
                || recipe.tickOutputs.containsKey(ItemRecipeCapability.CAP) || recipe.tickOutputs.containsKey(FluidRecipeCapability.CAP);
        append(recipe.getInputContents(ItemRecipeCapability.CAP), false, true);
        append(recipe.getInputContents(FluidRecipeCapability.CAP), true, true);
        append(recipe.getOutputContents(ItemRecipeCapability.CAP), false, false);
        append(recipe.getOutputContents(FluidRecipeCapability.CAP), true, false);
        for (Line line : lines) {
            if (line.section == Section.OUTPUT) yields.merge(line.key, line.amount, Math::addExact);
            if (line.probability()) chance = true;
        }
    }

    private void append(List<Content> contents, boolean fluid, boolean input) {
        if (contents == null) return;
        for (var c : contents) {
            Section section = !input ? Section.OUTPUT : c.chance == 0 ? Section.CATALYST : Section.INPUT;
            if (fluid) {
                FluidIngredient stack = FluidRecipeCapability.CAP.of(c.content).copy();
                var variants = stack.getStacks();
                long amount = stack.getAmount();
                if (variants.length == 0 || variants[0].isEmpty() || amount <= 0) { special = true; continue; }
                var key = IvRecipeInputs.fluidKey(variants[0]);
                stack.setAmount(1);
                lines.add(new Line(key, amount, section, c.chance, c.maxChance, variants.length > 1,
                        k -> k instanceof AEFluidKey f && stack.test(FluidStack.create(f.getFluid(), 1, f.getTag()))));
            } else {
                Ingredient ingredient = ItemRecipeCapability.CAP.of(c.content);
                var variants = ingredient.getItems();
                long amount = IvRecipeInputs.itemAmount(ingredient);
                if (variants.length == 0 || variants[0].isEmpty() || amount <= 0) { special = true; continue; }
                while (ingredient instanceof SizedIngredient sized) ingredient = sized.getInner();
                Ingredient test = ingredient;
                lines.add(new Line(AEItemKey.of(variants[0]), amount, section, c.chance, c.maxChance, variants.length > 1,
                        k -> k instanceof AEItemKey i && test.test(i.toStack(1))));
            }
        }
    }

    enum Match { NONE, UNSUPPORTED, CHECK, EXACT }

    Match match(PatternRead p) {
        if (special || p.special) return Match.UNSUPPORTED;
        long base = yields.getOrDefault(p.primary, 0L);
        if (base <= 0 || p.amount() % base != 0) return Match.NONE;
        long scale = p.amount() / base;
        if (scale <= 0) return Match.NONE;
        // A manually encoded processing pattern can leave out byproducts handled at the machine.
        // Every output it promises still has to agree with the very same operation count.
        if (!yields.keySet().containsAll(p.outputs.keySet())) return Match.UNSUPPORTED;
        for (var entry : p.outputs.entrySet()) {
            long actual = entry.getValue();
            if (actual / scale != yields.get(entry.getKey()) || actual % scale != 0) return Match.NONE;
        }
        var needs = new ArrayList<LongAllocation.Need<AEKey>>();
        List<Line> catalysts = new ArrayList<>();
        for (Line line : lines) {
            if (line.section == Section.INPUT) {
                if (line.amount > Long.MAX_VALUE / scale) return Match.NONE;
                needs.add(new LongAllocation.Need<>(line.accepts, line.amount * scale, true));
            } else if (line.section == Section.CATALYST) catalysts.add(line);
        }
        // No virtual key may satisfy a consumed input, even when both need the same fluid or item.
        var stock = new ArrayList<LongAllocation.Supply<AEKey>>();
        p.inputs.forEach((k, v) -> stock.add(new LongAllocation.Supply<>(k, v, true)));
        var consumed = LongAllocation.plan(stock, needs);
        if (consumed == null) return Match.NONE;
        for (var input : p.inputs.entrySet()) {
            long extra = input.getValue() - consumed.getOrDefault(input.getKey(), 0L);
            if (extra > 0 && catalysts.stream().noneMatch(c -> c.accepts.test(input.getKey()))) return Match.NONE;
        }
        for (var key : p.virtual.keySet())
            if (catalysts.stream().noneMatch(c -> c.accepts.test(key))) return Match.NONE;
        if (catalysts.isEmpty()) return Match.EXACT;
        var supplied = p.conditions();
        for (var catalyst : catalysts) {
            if (IvBuffers.isCircuit(catalyst.key)
                    && (supplied.keySet().stream().anyMatch(IvBuffers::isCircuit) || p.inputs.keySet().stream().anyMatch(IvBuffers::isCircuit))
                    && catalyst.provided(supplied) == null && catalyst.provided(p.inputs) == null) return Match.NONE;
            needs.add(new LongAllocation.Need<>(catalyst.accepts, catalyst.amount, false));
        }
        supplied.forEach((k, v) -> stock.add(new LongAllocation.Supply<>(k, v, false)));
        return LongAllocation.plan(stock, needs) == null ? Match.CHECK : Match.EXACT;
    }

    boolean uncertain() { return chance; }
    Map<AEKey,Long> outputs() { return Collections.unmodifiableMap(yields); }
    List<Line> lines() { return Collections.unmodifiableList(lines); }
    boolean alternatives() { return lines.stream().anyMatch(Line::alternatives); }
    boolean unsupported() { return special || lines.size() > ReviewNetwork.MAX_LINES; }
    List<Line> fixed() { return lines.stream().filter(l -> l.section == Section.CATALYST).toList(); }
    boolean consumesCircuit() {
        return lines.stream().anyMatch(l -> l.section == Section.INPUT && IvBuffers.isCircuit(l.key));
    }
    int catalystCount() { return (int) lines.stream().filter(l -> l.section == Section.CATALYST).count(); }
    boolean omitsOutputs(PatternRead p) { return p.outputs.size() < yields.size(); }

    /** A smaller and a larger machine may both accept the pattern. Never infer a machine, power or time. */
    boolean sameMaterials(RecipeReview other) {
        if (lines.size() != other.lines.size()) return false;
        for (int i=0; i<lines.size(); i++) {
            Line a=lines.get(i), b=other.lines.get(i);
            if (a.section != b.section || !a.key.equals(b.key) || a.amount!=b.amount ||
                    a.alternatives || b.alternatives || a.chance!=b.chance || a.max!=b.max) return false;
        }
        return true;
    }

    Route commonMaterials(PatternRead p) {
        return new Route("", "", "", 0, 0, yields.get(p.primary), chance, true,
                lines.stream().limit(ReviewNetwork.MAX_LINES).map(l -> l.material(p)).toList());
    }

    Route describe(AEKey product, PatternRead current, String machine) {
        long amount = yields.getOrDefault(product, 0L);
        var materials = lines.stream().limit(ReviewNetwork.MAX_LINES).map(l -> l.material(current)).toList();
        return new Route(recipe.id.toString(), recipe.recipeType.registryName.toString(), machine,
                RecipeHelper.getInputEUt(recipe), recipe.duration, amount, chance,
                special || !recipe.conditions.isEmpty() || lines.size() > materials.size(), materials);
    }

    static Route unrecognized(PatternRead read) {
        return new Route("", "", "", 0, 0, read.amount(), false, read.special || read.raw.size() > ReviewNetwork.MAX_LINES,
                read.raw.stream().limit(ReviewNetwork.MAX_LINES).toList());
    }
}

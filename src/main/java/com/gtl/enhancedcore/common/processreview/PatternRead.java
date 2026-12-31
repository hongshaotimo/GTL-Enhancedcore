package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.*;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AEProcessingPattern;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvPatternAdmission;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import com.gtl.enhancedcore.mixin.gtlcore.PatternCutBufferAccess;
import com.gtl.enhancedcore.mixin.processreview.SlotProgramAccess;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.data.GTLItems;
import org.gtlcore.gtlcore.common.item.VirtualIngredientBehavior;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata;

/** Decode a copy of the actual slot, before the provider strips local catalysts for AE. */
final class PatternRead {
    record Signature(Object identity, AEKey main, Map<AEKey, Long> inputs, Map<AEKey, Long> virtual,
                     Map<AEKey, Long> outputs, Set<ResourceLocation> types, Map<AEKey, Long> defaults) {}
    final Map<AEKey, Long> inputs = new LinkedHashMap<>(), outputs = new LinkedHashMap<>();
    final Map<AEKey, Long> virtual = new LinkedHashMap<>(), local = new LinkedHashMap<>(), shared = new LinkedHashMap<>();
    final Map<AEKey, Long> physical = new LinkedHashMap<>();
    final Set<AEKey> virtualInSlot = new HashSet<>();
    final List<Material> raw = new ArrayList<>();
    Set<ResourceLocation> types = Set.of();
    AEKey primary;
    ResourceLocation recipeId, craftingId;
    boolean processing, special, broken;
    private AEItemKey definition;

    static PatternRead read(ReviewAccess.Source source, int slot, ItemStack stack) {
        PatternRead p = new PatternRead();
        p.definition = AEItemKey.of(stack);
        ItemStack copy = stack.copy();
        var details = PatternDetailsHelper.decodePattern(copy, source.level(), false);
        if (details == null || details.getOutputs().length == 0 || details.getPrimaryOutput() == null)
            return broken(stack);
        p.processing = details instanceof AEProcessingPattern;
        var tag = copy.getTag();
        if (tag != null && p.processing && tag.contains(PatternQuery.MARKER)) {
            p.recipeId = ResourceLocation.tryParse(tag.getString(PatternQuery.MARKER));
            if (p.recipeId==null) p.special=true;
        }
        // AE's decoder replays the 3x3 layout, substitutions and result against this level.
        if (tag != null && details instanceof appeng.crafting.pattern.AECraftingPattern)
            p.craftingId = ResourceLocation.tryParse(tag.getString("recipe"));
        p.types = Set.copyOf(PatternQuickUploadMetadata.readRecipeTypeIds(copy));
        p.primary = details.getPrimaryOutput().what();
        for (var input : details.getInputs()) {
            GenericStack[] choices = input.getPossibleInputs();
            if (choices.length == 0 || choices[0] == null || input.getMultiplier() <= 0) return broken(stack);
            AEKey key = choices[0].what();
            long count = Math.multiplyExact(choices[0].amount(), input.getMultiplier());
            if (count <= 0) return broken(stack);
            if (choices.length > 1 && p.processing) p.special = true;
            if (key instanceof AEItemKey item && GTLItems.VIRTUAL_INGREDIENT.isIn(item.toStack())) {
                ItemStack token = item.toStack();
                var payload = token(token);
                p.virtual.putAll(payload);
                p.raw.add(new Material(icon(payload.keySet().iterator().next()), count, Section.CATALYST,
                        Supply.VIRTUAL, 1, 1, false));
            } else {
                p.inputs.merge(key, count, Math::addExact);
                p.raw.add(new Material(icon(key), count, Section.RAW, Supply.NONE, 1, 1, choices.length > 1));
            }
        }
        for (var output : details.getOutputs()) {
            if (output == null || output.amount() <= 0) return broken(stack);
            p.outputs.merge(output.what(), output.amount(), Math::addExact);
            p.raw.add(new Material(icon(output.what()), output.amount(), Section.OUTPUT, Supply.NONE, 1, 1, false));
        }
        if (p.processing && source.owner() instanceof MEPatternBufferPartMachine buffer) {
            p.readSlot(buffer, slot);
            p.readShared(buffer);
            if (p.virtual.keySet().stream().anyMatch(IvBuffers::isCircuit) || p.inputs.keySet().stream().anyMatch(IvBuffers::isCircuit)) {
                p.local.keySet().removeIf(IvBuffers::isCircuit);
                p.shared.keySet().removeIf(IvBuffers::isCircuit);
            }
        }
        return p;
    }

    static PatternRead supplies(MEPatternBufferPartMachine buffer, int slot) {
        PatternRead result = slotSupplies(buffer, slot);
        result.readShared(buffer);
        return result;
    }

    static PatternRead slotSupplies(MEPatternBufferPartMachine buffer, int slot) {
        PatternRead result = new PatternRead();
        result.readSlot(buffer, slot);
        return result;
    }
    private void readSlot(MEPatternBufferPartMachine buffer, int slot) {
        // The recipe cache is populated lazily, in particular for unformed or recently edited buffers.
        // Read the slot itself without triggering a cache rebuild or counting the same supply twice.
        var access = (PatternCutBufferAccess) buffer;
        var slotItems = access.enhancedcore$cutItems()[slot];
        for (int i = 0; i < slotItems.getSlots(); i++) {
            var item = slotItems.getStackInSlot(i);
            if (item.isEmpty()) continue;
            if (GTLItems.VIRTUAL_INGREDIENT.isIn(item)) {
                token(item).forEach((key, amount) -> {
                    virtualInSlot.add(key);
                    add(local, key, amount);
                });
            } else {
                add(local, AEItemKey.of(item), item.getCount());
                add(physical, AEItemKey.of(item), item.getCount());
            }
        }
        var slotFluids = access.enhancedcore$cutFluids()[slot];
        for (int i = 0; i < slotFluids.getTanks(); i++) {
            var fluid = slotFluids.getFluidInTank(i);
            if (!fluid.isEmpty()) {
                add(local, IvRecipeInputs.fluidKey(fluid), fluid.getAmount());
                add(physical, IvRecipeInputs.fluidKey(fluid), fluid.getAmount());
            }
        }
        // getCircuitForRecipe returns a resolved fallback. A programmed slot masks the shared
        // selector there, so read the two sources separately, including a real circuit zero.
        Object[] internal=buffer.getInternalInventory();
        var circuit = ((SlotProgramAccess)internal[slot]).enhancedcore$localProgramCache().getCircuitStack();
        if (circuit!=null && !circuit.isEmpty()) local.put(AEItemKey.of(circuit), 1L);
    }

    void readShared(MEPatternBufferPartMachine buffer) {
        var programs=buffer.getSharedCircuitInventory();
        for (int i=0; i<programs.getSlots();i++) {
            var circuit=programs.getStackInSlot(i);
            if (!circuit.isEmpty()) shared.put(AEItemKey.of(circuit),1L);
        }
        var items = buffer.getSharedCatalystInventory();
        for (int i = 0; i < items.getSlots(); i++) {
            var item = items.getStackInSlot(i);
            if (!item.isEmpty()) add(shared, AEItemKey.of(item), item.getCount());
        }
        var fluids = buffer.getSharedCatalystTank();
        for (int i = 0; i < fluids.getTanks(); i++) {
            var fluid = fluids.getFluidInTank(i);
            if (!fluid.isEmpty()) add(shared, IvRecipeInputs.fluidKey(fluid), fluid.getAmount());
        }
    }

    private static Map<AEKey, Long> token(ItemStack token) {
        return IvPatternAdmission.<AEKey>token(VirtualIngredientBehavior.payloadItemKey(token),
                VirtualIngredientBehavior.payloadFluidKey(token), IvBuffers::isCircuit);
    }

    static PatternRead broken(ItemStack stack) {
        PatternRead p = new PatternRead();
        p.broken = true;
        p.primary = p.definition = AEItemKey.of(stack);
        return p;
    }

    static void add(Map<AEKey, Long> values, AEKey key, long count) {
        if (count > 0) values.merge(key, count, (a, b) -> a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b);
    }

    Map<AEKey, Long> conditions() {
        var result = new LinkedHashMap<>(local);
        shared.forEach((key, value) -> add(result, key, value));
        virtual.forEach((key, value) -> add(result, key, value));
        return result;
    }

    Signature signature() {
        // Crafting pattern layout and substitution flags are part of their identity. Processing lore/author are not.
        Map<AEKey, Long> defaults = new HashMap<>(local);
        shared.forEach((key, value) -> { if (IvBuffers.isCircuit(key)) add(defaults, key, value); });
        return new Signature(!processing || special ? definition : null, primary, inputs, virtual, outputs, types, defaults);
    }

    long amount() { return outputs.getOrDefault(primary, 0L); }

    static IconKey icon(AEKey key) {
        int circuit = -1;
        var tag = key instanceof AEFluidKey f ? f.getTag() : key instanceof AEItemKey i ? i.getTag() : null;
        if (key instanceof AEItemKey item && IvBuffers.isCircuit(item))
            circuit = IntCircuitBehaviour.getCircuitConfiguration(item.toStack());
        return new IconKey(key.getId().toString(), key instanceof AEFluidKey, circuit, tag == null ? 0 : tag.hashCode());
    }
}

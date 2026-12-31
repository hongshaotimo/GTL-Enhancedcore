package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gtl.enhancedcore.common.performance.PatternIngredients;
import com.gtladd.gtladditions.api.machine.IWidePatternSlot;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.ints.Int2ReferenceArrayMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceArrayMap;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = MEPatternBufferPartMachine.class, remap = false)
public abstract class PatternIngredientSourceMixin extends MEPatternBufferPartMachineBase implements PatternIngredients {
    protected PatternIngredientSourceMixin(IMachineBlockEntity holder, IO io) { super(holder, io); }

    /**
     * Build Core's final slot map in insertion order. All ingredient lists belong to this query.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Int2ReferenceArrayMap<?> enhancedcore$patternIngredients(Int2ReferenceArrayMap<?> empty) {
        int[] active = getActiveAndUnCachedSlots(); // Includes the IV isolation gate.
        if (active.length == 0) return empty;
        var rows = (Reference2ReferenceArrayMap<RecipeCapability<?>, List<?>>[])
                new Reference2ReferenceArrayMap<?, ?>[active.length];
        var sharedItems = (List<ItemStack>) (Object) getSharedCatalystInventory().getContents();
        var sharedFluids = (List<FluidStack>) (Object) getSharedCatalystTank().getContents();
        for (int i = 0; i < active.length; i++) {
            int index = active[i];
            var slot = getInternalSlot(index);
            ObjectList<ItemStack> items;
            ObjectList<FluidStack> fluids;
            if (slot instanceof IWidePatternSlot wide && slot instanceof PatternIngredients.Supplies supplies) {
                items = new ObjectArrayList<>(2);
                fluids = new ObjectArrayList<>(0);
                PatternIngredients.readWide(wide, items, fluids);
                supplies.enhancedcore$appendSupplies(items, fluids);
            } else {
                items = slot.getLimitItemStackInput();
                // Reading the items can prune the last empty entry of an ordinary slot.
                fluids = slot.isActive() && !hasRecipeCacheInSlot(index) ? slot.getLimitFluidStackInput() : null;
            }
            var circuit = getCircuitForRecipe(index);
            if (!circuit.isEmpty()) items.add(circuit);
            items.addAll(sharedItems);
            var row = new Reference2ReferenceArrayMap<RecipeCapability<?>, List<?>>(2);
            row.put(ItemRecipeCapability.CAP, items);
            if (fluids != null) {
                fluids.addAll(sharedFluids);
                row.put(FluidRecipeCapability.CAP, fluids);
            }
            rows[i] = row;
        }
        return new Int2ReferenceArrayMap<>(active, rows);
    }
}

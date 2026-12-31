package com.gtl.enhancedcore.common.performance;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.integration.ae2.WideSlotViews;
import com.gtladd.gtladditions.api.machine.IWidePatternSlot;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.ints.Int2ReferenceArrayMap;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.api.capability.IMERecipeHandler;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** The two native handlers read the same slot indices. Proxies and custom handlers own their traversal. */
public interface PatternIngredients {
    static PatternIngredients source(IMERecipeHandler<?, ?>[] handlers) {
        if (handlers.length != 2 || !(handlers[0] instanceof MachineTrait trait)
                || !(trait.getMachine() instanceof MEPatternBufferPartMachine machine)
                || !(machine instanceof PatternIngredients source)) return null;
        if (machine.getClass() != MEPatternBufferPartMachine.class
                && machine.getClass() != MESuperPatternBufferPartMachine.class) return null;
        var nativeHandlers = machine.getMERecipeHandlerTraits();
        return handlers[0] == nativeHandlers.left() && handlers[1] == nativeHandlers.right() ? source : null;
    }

    Int2ReferenceArrayMap<?> enhancedcore$patternIngredients(Int2ReferenceArrayMap<?> empty);

    /** ADD keeps both channels in a single table. Iterate once in ADD's existing order. */
    static void readWide(IWidePatternSlot slot, ObjectList<ItemStack> items, ObjectList<FluidStack> fluids) {
        for (var it = slot.wideInputs().object2ObjectEntrySet().fastIterator(); it.hasNext();) {
            var entry = it.next();
            var amount = entry.getValue();
            if (amount == null || !amount.isPositive()) continue;
            if (entry.getKey() instanceof AEItemKey item) items.add(item.toStack(amount.intValue()));
            else if (entry.getKey() instanceof AEFluidKey fluid) fluids.add(WideSlotViews.fluid(fluid, amount.longValue()));
        }
    }

    /** Keep the slot's own catalyst and virtual-input hooks when reading both channels together. */
    interface Supplies {
        void enhancedcore$appendSupplies(ObjectList<ItemStack> items, ObjectList<FluidStack> fluids);
    }
}

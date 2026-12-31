package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.performance.PatternIngredients;
import com.gtl.enhancedcore.common.performance.SmallCompoundTag;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Core serializes every slot, including unused ones. ADD appends its 128-bit inputs to the same tag. */
@Mixin(targets = "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase$InternalSlot",
        remap = false)
public abstract class PatternSlotTagMixin implements PatternIngredients.Supplies {
    @Shadow protected abstract void appendLimitItemCatalystInputs(ObjectList<ItemStack> items);
    @Shadow protected abstract void appendVirtualItemInputs(ObjectList<ItemStack> items);
    @Shadow protected abstract void appendLimitFluidCatalystInputs(ObjectList<FluidStack> fluids);
    @Shadow protected abstract void appendVirtualFluidInputs(ObjectList<FluidStack> fluids);

    @Override
    public void enhancedcore$appendSupplies(ObjectList<ItemStack> items, ObjectList<FluidStack> fluids) {
        appendLimitItemCatalystInputs(items);
        appendVirtualItemInputs(items);
        appendLimitFluidCatalystInputs(fluids);
        appendVirtualFluidInputs(fluids);
    }

    @Redirect(method = "serializeNBT()Lnet/minecraft/nbt/CompoundTag;", at = @At(value = "NEW",
            target = "()Lnet/minecraft/nbt/CompoundTag;"), require = 1, allow = 1)
    private CompoundTag enhancedcore$slotData() {
        return new SmallCompoundTag();
    }
}

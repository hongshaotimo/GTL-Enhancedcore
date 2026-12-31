package com.gtl.enhancedcore.mixin.gtladditions;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import com.gtl.enhancedcore.integration.ae2.WideSlotViews;
import com.gtladd.gtladditions.api.machine.IWidePatternSlot;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Build exactly one projection. RETURN hooks used to discard a fully populated upstream map. */
@Mixin(targets = "com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine$SuperPatternBufferInternalSlot", remap = false)
public abstract class SuperBufferWideInventoryMixin {
    @Inject(method = "getItemInventory", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$projectItemBatch(CallbackInfoReturnable<Object2LongOpenHashMap<AEItemKey>> cir) {
        cir.setReturnValue(WideSlotViews.amounts((IWidePatternSlot) this, AEItemKey.class));
    }

    @Inject(method = "getFluidInventory", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$projectFluidBatch(CallbackInfoReturnable<Object2LongOpenHashMap<AEFluidKey>> cir) {
        cir.setReturnValue(WideSlotViews.amounts((IWidePatternSlot) this, AEFluidKey.class));
    }

    @Inject(method = "getItemStackInputMap", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$projectItemStackBatch(CallbackInfoReturnable<Object2LongMap<ItemStack>> cir) {
        cir.setReturnValue(WideSlotViews.items((IWidePatternSlot) this));
    }

    @Inject(method = "getFluidStackInputMap", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void enhancedcore$projectFluidStackBatch(CallbackInfoReturnable<Object2LongMap<FluidStack>> cir) {
        cir.setReturnValue(WideSlotViews.fluids((IWidePatternSlot) this));
    }
}

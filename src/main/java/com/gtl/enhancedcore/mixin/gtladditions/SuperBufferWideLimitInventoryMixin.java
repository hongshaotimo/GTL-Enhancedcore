package com.gtl.enhancedcore.mixin.gtladditions;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import com.gtl.enhancedcore.integration.ae2.WideSlotViews;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** ADD overrides the Core methods. Keep its own saturated counts, catalysts and virtual supplies. */
@Mixin(targets = "com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine$SuperPatternBufferInternalSlot", remap = false)
public abstract class SuperBufferWideLimitInventoryMixin {
    @Redirect(method = "getLimitFluidStackInput", at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;create(Lnet/minecraft/world/level/material/Fluid;J)"
                    + "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;"), require = 1, allow = 1)
    private FluidStack enhancedcore$keepFluidIdentity(Fluid fluid, long amount, @Local AEKey key) {
        return WideSlotViews.fluid((AEFluidKey) key, amount);
    }
}

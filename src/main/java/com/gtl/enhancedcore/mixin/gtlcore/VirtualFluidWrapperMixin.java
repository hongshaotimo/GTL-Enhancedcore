package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import com.gtl.enhancedcore.integration.ae2.WideSlotViews;
import org.gtlcore.gtlcore.integration.ae2.pattern.VirtualIngredientEncoding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = VirtualIngredientEncoding.class, remap = false)
public abstract class VirtualFluidWrapperMixin {
    @Redirect(method = "wrapIfNotConsumed", at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;create(Lnet/minecraft/world/level/material/Fluid;J)"
                    + "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;"), require = 1, allow = 1)
    private static FluidStack enhancedcore$wrapFluid(Fluid fluid, long amount, @Local AEFluidKey key) {
        return WideSlotViews.fluid(key, amount);
    }
}

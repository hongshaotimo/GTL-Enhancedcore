package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import org.gtlcore.gtlcore.common.item.VirtualIngredientBehavior;
import org.gtlcore.gtlcore.integration.ae2.pattern.VirtualIngredientEncoding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Preserve the distinction between virtual fluids made from different NBT payloads. */
@Mixin(value = {VirtualIngredientBehavior.class, VirtualIngredientEncoding.class}, remap = false)
public abstract class VirtualFluidKeyMixin {
    @Redirect(method = {"payloadFluidKey", "notConsumedKeys"}, at = @At(value = "INVOKE",
            target = "Lappeng/api/stacks/AEFluidKey;of(Lnet/minecraft/world/level/material/Fluid;)Lappeng/api/stacks/AEFluidKey;"),
            require = 1, allow = 1)
    private static AEFluidKey enhancedcore$payloadKey(Fluid fluid, @Local FluidStack stack) {
        return AEFluidKey.of(fluid, stack.getTag());
    }
}

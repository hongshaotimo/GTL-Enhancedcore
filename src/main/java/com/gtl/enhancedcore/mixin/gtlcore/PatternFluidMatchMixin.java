package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import org.gtlcore.gtlcore.api.item.tool.ae2.patternTool.Ae2GtmProcessingPattern;
import org.gtlcore.gtlcore.integration.ae2.handler.SlotCacheManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The two lookup paths and the input/output loops of the native pattern tool use the same identity. */
@Mixin(value = {SlotCacheManager.class, Ae2GtmProcessingPattern.class},
        targets = "com.gtladd.gtladditions.utils.wideBuffer.SlotCacheManagerExtensions", remap = false)
public abstract class PatternFluidMatchMixin {
    @Redirect(method = {"findBestFluidMatch", "findBestFluidMatchSimulate",
            "getBestFluidMatch", "getBestFluidMatchSimulate", "of"}, at = @At(value = "INVOKE",
            target = "Lappeng/api/stacks/AEFluidKey;of(Lnet/minecraft/world/level/material/Fluid;)Lappeng/api/stacks/AEFluidKey;"),
            require = 2, allow = 2)
    private static AEFluidKey enhancedcore$matchKey(Fluid fluid, @Local FluidStack stack) {
        return AEFluidKey.of(fluid, stack.getTag());
    }
}

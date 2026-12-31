package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Index each catalyst, its exclusion from consumption and the recipe signature by the same key. */
@Mixin(value = MEPatternBufferPartMachine.class, targets = {
        "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine$PatternBufferInternalSlot",
        "org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadRecipeTypeResolver$PatternSignature"
}, remap = false)
public abstract class PatternFluidCatalystMixin {
    @Redirect(method = {"reCalculateCatalystFluidMap", "testCatalystFluidInternal", "addFluidContent"},
            at = @At(value = "INVOKE", target = "Lappeng/api/stacks/AEFluidKey;of(Lnet/minecraft/world/level/material/Fluid;)Lappeng/api/stacks/AEFluidKey;"),
            require = 1, allow = 1)
    private AEFluidKey enhancedcore$catalystKey(Fluid fluid, @Local FluidStack stack) {
        return AEFluidKey.of(fluid, stack.getTag());
    }
}

package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import com.gtladd.gtladditions.utils.wideBuffer.WideBufferTools;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The async writer already includes NBT. Match it in the four synchronous output handlers. */
@Mixin(value = WideBufferTools.class, targets = {
        "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachine$2",
        "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferRecipeHandlerTraitBase$MEFluidHandlerBase",
        "com.gtladd.gtladditions.common.machine.multiblock.part.MESuperExtendedOutputPartMachine$createFluidOutputHandler$1"
}, remap = false)
public abstract class PatternFluidOutputMixin {
    @Redirect(method = {"meHandleRecipeOutputInner", "fluidOutputs"}, at = @At(value = "INVOKE",
            target = "Lappeng/api/stacks/AEFluidKey;of(Lnet/minecraft/world/level/material/Fluid;)Lappeng/api/stacks/AEFluidKey;"),
            require = 1, allow = 1)
    private AEFluidKey enhancedcore$outputKey(Fluid fluid, @Local FluidStack output) {
        return AEFluidKey.of(fluid, output.getTag());
    }
}

package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import com.gtl.enhancedcore.integration.ae2.WideSlotViews;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = {
        "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase$InternalSlot",
        "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine$PatternBufferInternalSlot"
}, remap = false)
public abstract class PatternFluidLimitMixin {
    @Redirect(method = {"getLimitFluidStackInput", "appendLimitFluidCatalystInputs"}, at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;create(Lnet/minecraft/world/level/material/Fluid;J)"
                    + "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;"), require = 1, allow = 1)
    private FluidStack enhancedcore$showEntry(Fluid fluid, long amount, @Local Object2LongMap.Entry<AEFluidKey> entry) {
        return WideSlotViews.fluid(entry.getKey(), amount);
    }
}

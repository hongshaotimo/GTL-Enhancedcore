package com.gtl.enhancedcore.mixin.gtlcore;

import appeng.api.stacks.AEFluidKey;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.world.level.material.Fluid;
import com.gtl.enhancedcore.integration.ae2.WideSlotViews;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep the same key in simulated requirements and the normal hatch's one-unit inventory view. */
@Mixin(targets = "org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachineBase$InternalSlot",
        remap = false)
public abstract class PatternFluidViewMixin {
    @Redirect(method = {"getFluidStackInputMap", "appendVirtualFluidInputs"}, at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;create(Lnet/minecraft/world/level/material/Fluid;J)"
                    + "Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;"), require = 3, allow = 3)
    private FluidStack enhancedcore$showFluid(Fluid fluid, long amount, @Local AEFluidKey key) {
        return WideSlotViews.fluid(key, amount);
    }

    @Redirect(method = {"testVirtualFluidInternal", "coversFluid"}, at = @At(value = "INVOKE",
            target = "Lappeng/api/stacks/AEFluidKey;of(Lnet/minecraft/world/level/material/Fluid;)Lappeng/api/stacks/AEFluidKey;"),
            require = 2, allow = 2)
    private AEFluidKey enhancedcore$virtualKey(Fluid fluid, @Local FluidStack stack) {
        return AEFluidKey.of(fluid, stack.getTag());
    }
}

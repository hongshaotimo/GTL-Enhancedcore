package com.gtl.enhancedcore.mixin.gtlcore;

import com.gtl.enhancedcore.common.performance.PatternCatalystTanks;
import com.lowdragmc.lowdraglib.misc.FluidTransferList;
import com.lowdragmc.lowdraglib.side.fluid.IFluidTransfer;
import java.util.List;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = MEPatternBufferPartMachine.class, remap = false)
public abstract class PatternCatalystTanksMixin {
    // Only the per-slot catalyst array in GTLCore fix2, also initialized by the ADD subclass.
    @Redirect(method = "lambda$new$4(I)Lcom/lowdragmc/lowdraglib/misc/FluidTransferList;",
            at = @At(value = "NEW", target = "(Ljava/util/List;)Lcom/lowdragmc/lowdraglib/misc/FluidTransferList;"),
            require = 1, allow = 1)
    private static FluidTransferList enhancedcore$catalystTanks(List<IFluidTransfer> tanks) {
        return new PatternCatalystTanks(tanks);
    }
}

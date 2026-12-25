package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.recipe.HeartOfCosmosEnergyMath;
import com.gtladd.gtladditions.utils.recipe.MachineUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import java.math.BigDecimal;

/** Pinned native Cosmos calculation: its shared ordinary/concurrent energy helper multiplies
 * two longs before conversion. Optional auxiliary fluid calls also used overflowing 100*p. */
@Mixin(targets="com.gtladd.gtladditions.common.machine.multiblock.controller.HeartOfTheCosmos$Companion$HeartOfTheCosmosLogic",remap=false)
public abstract class HeartOfCosmosEnergyMixin {
    @WrapOperation(method="calculateWirelessEu",at=@At(value="INVOKE",
            target="Ljava/math/BigDecimal;valueOf(J)Ljava/math/BigDecimal;",ordinal=1),require=1,allow=1)
    private BigDecimal heart$exactParallelPower(long alreadyOverflowed,Operation<BigDecimal> original,
            @Local(argsOnly=true,ordinal=0) long parallel,@Local(argsOnly=true,ordinal=1) long multiplier) {
        return HeartOfCosmosEnergyMath.parallelPower(parallel,multiplier);
    }

    // Slots 12/13 are the real batch parallel in the pinned ordinary builder; both calls are optional helpers.
    @WrapOperation(method="buildFinalWirelessRecipe",at=@At(value="INVOKE",
            target="Lcom/gregtechceu/gtceu/api/data/chemical/material/Material;getFluid(J)Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;"),require=2,allow=2)
    private FluidStack heart$ordinaryAuxiliary(Material material,long wrappedDemand,Operation<FluidStack> original,
            @Local(index=12) long parallel) {
        long demand=HeartOfCosmosEnergyMath.normalAuxiliary(parallel);
        return demand>0?original.call(material,demand):FluidStack.empty();
    }

    // Native resonance auxiliary multiplier is the double in slots 9/10; actual parallel is 18/19.
    // Keep the exact upstream rounding on the ordinary safe path; only recompute overflow/invalid demand.
    @WrapOperation(method="startConcurrentProcesses",at=@At(value="INVOKE",
            target="Lkotlin/math/MathKt;roundToLong(D)J"),require=1,allow=1)
    private long heart$concurrentAuxiliary(double nativeAmount,Operation<Long> original,
            @Local(index=18) long parallel,@Local(index=9) double scale) {
        if(HeartOfCosmosEnergyMath.normalAuxiliary(parallel)>0&&Double.isFinite(scale)&&scale>0&&scale<=1)
            return original.call(nativeAmount);
        return HeartOfCosmosEnergyMath.reducedAuxiliary(parallel,scale);
    }

    @WrapOperation(method="startConcurrentProcesses",at=@At(value="INVOKE",
            target="Lcom/gregtechceu/gtceu/api/data/chemical/material/Material;getFluid(J)Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;"),require=2,allow=2)
    private FluidStack heart$nonzeroConcurrentFluid(Material material,long demand,Operation<FluidStack> original) {
        return demand>0?original.call(material,demand):FluidStack.empty();
    }

    // Native InputBuilder.execute returns true for an empty request. Only these four optional
    // Cosmos calls deny an unavailable/empty request; ordinary machines' policies stay untouched.
    @WrapOperation(method={"buildFinalWirelessRecipe","startConcurrentProcesses"},at=@At(value="INVOKE",
            target="Lcom/gtladd/gtladditions/utils/recipe/MachineUtil;inputFluid(Lcom/gregtechceu/gtceu/api/machine/multiblock/WorkableMultiblockMachine;Lcom/lowdragmc/lowdraglib/side/fluid/FluidStack;)Z"),require=4,allow=4)
    private boolean heart$requireRealAuxiliary(MachineUtil util,WorkableMultiblockMachine machine,FluidStack stack,Operation<Boolean> original) {
        return !stack.isEmpty()&&stack.getAmount()>0&&original.call(util,machine,stack);
    }
}

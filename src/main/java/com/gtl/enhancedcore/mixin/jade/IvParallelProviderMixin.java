package com.gtl.enhancedcore.mixin.jade;

import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.machine.TieredParallelMachine;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks;
import com.gtl.enhancedcore.common.recipe.GalaxyIndependentRecipeEngine;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import snownee.jade.api.BlockAccessor;

/** Supply the effective thread count to GTLAdditions' existing Jade row. */
@Mixin(targets = "com.gregtechceu.gtceu.integration.jade.provider.ParallelProvider",
        priority = 900, remap = false)
public abstract class IvParallelProviderMixin {
    // A single selected recipe cannot represent three independent amounts and sub-tick multipliers.
    // IvOrderInfoProvider reports the actual three parallel counts, also with ordinary hatches.
    @Inject(method = "appendServerData(Lnet/minecraft/nbt/CompoundTag;Lsnownee/jade/api/BlockAccessor;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void gtle$individualFurnaces(CompoundTag data, BlockAccessor accessor, CallbackInfo ci) {
        if (accessor.getBlockEntity() instanceof MetaMachineBlockEntity entity
                && entity.getMetaMachine() instanceof com.gtl.enhancedcore.common.machine.dt3.Dt3Machine) ci.cancel();
    }

    @Inject(method = "appendServerData(Lnet/minecraft/nbt/CompoundTag;Lsnownee/jade/api/BlockAccessor;)V",
            at = @At("TAIL"), remap = false, require = 1)
    private void gtle$effectiveThreads(CompoundTag data, BlockAccessor accessor, CallbackInfo ci) {
        if (!(accessor.getBlockEntity() instanceof MetaMachineBlockEntity entity)
                || !(entity.getMetaMachine() instanceof WorkableElectricMultiblockMachine machine)
                || !machine.isFormed()) return;

        // ADD owns the tooltip wording and GOLD number style; it reads this shared key.
        if (IvMachineScope.unlimited(machine)) {
            data.putLong("parallel", -114514L);
            data.putLong("threads", -114514L);
            return;
        }
        if (GalaxyLinks.crossRecipeEnabledByConnection(machine)
                && GalaxyIndependentRecipeEngine.supports(machine.getRecipeLogic())) {
            data.putLong("threads", GalaxyIndependentRecipeEngine.threads(machine.getRecipeLogic()));
            return;
        }
        if (ThreadHatches.extra(machine) > 0 && !IvMachineScope.crossRecipeEnabled(machine)) {
            data.putLong("threads", com.gtl.enhancedcore.common.recipe.iv.IvMachineDisplay.plainThreads(machine));
            return;
        }
        if (!IvMachineScope.crossRecipeEnabled(machine)
                || !(IvMachineScope.nativeTarget(machine) || machine instanceof TieredParallelMachine)) return;
        data.putLong("parallel", IvMachineScope.unlimitedParallel(machine) ? -114514L : IvMachineScope.parallel(machine, null));
        if (IvMachineScope.unlimitedThreads(machine)) data.putLong("threads", -114514L);
        else if (IvMachineScope.threads(machine) > 1) data.putLong("threads", IvMachineScope.threads(machine));
        else data.remove("threads");
    }
}

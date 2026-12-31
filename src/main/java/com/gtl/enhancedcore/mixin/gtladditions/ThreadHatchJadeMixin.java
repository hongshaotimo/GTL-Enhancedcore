package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;
import com.gtl.enhancedcore.common.recipe.GalaxyRecipeBatch;
import com.gtl.enhancedcore.common.recipe.SingleRecipeParallel;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineDisplay;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import snownee.jade.api.BlockAccessor;

/** ADD 3.6.12 short-circuits GT's provider when it emits the nested parallel breakdown. */
@Pseudo
@Mixin(targets = "com.gtladd.gtladditions.integration.jade.provider.JadeParallelHelper", remap = false)
public abstract class ThreadHatchJadeMixin {
    @Inject(method = "appendServerData", at = @At("RETURN"), cancellable = true, require = 1)
    private static void enhancedcore$effectiveThreads(CompoundTag tag, BlockAccessor accessor,
                                                       CallbackInfoReturnable<Boolean> cir) {
        if (!(accessor.getBlockEntity() instanceof IMachineBlockEntity entity)
                || !(entity.getMetaMachine() instanceof WorkableElectricMultiblockMachine machine)
                || ThreadHatches.extra(machine) < 1 || !machine.isFormed()) return;
        var data = tag.getCompound("gtladditions:parallel");
        // Plain RecipeLogic controllers (e.g. a vacuum freezer) do not report an
        // IParallelInfo base. Supply ADD's whole record so its native renderer runs.
        if (!tag.contains("gtladditions:parallel")) {
            if (cir.getReturnValueZ() || !GalaxyRecipeBatch.applicable(machine.getRecipeLogic())) return;
            data.putLong("base", IvMachineScope.parallel(machine, null));
            data.putInt("processes", 1);
            data.putLongArray("actual", new long[]{0, SingleRecipeParallel.current(machine)});
            tag.put("gtladditions:parallel", data);
            cir.setReturnValue(true);
        } else if (SingleRecipeParallel.galaxyRecipes(machine) >= 0) {
            data.putLongArray("actual", new long[]{0, SingleRecipeParallel.current(machine)});
        }
        if (data.getLong("threads") < 0 || data.getLong("threads") == Long.MAX_VALUE) return;
        long threads = IvMachineScope.crossRecipeEnabled(machine) ? IvMachineScope.threads(machine)
                : IvMachineDisplay.plainThreads(machine);
        data.putLong("threads", threads);
    }
}

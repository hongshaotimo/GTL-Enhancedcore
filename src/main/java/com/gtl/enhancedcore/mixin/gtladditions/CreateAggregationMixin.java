package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.structure.CreateAggregation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep ADD's single progress-19 input test, payment and output selection. */
@Mixin(targets = "com.gtladd.gtladditions.common.modify.MultiBlockModify", remap = false)
public abstract class CreateAggregationMixin {
    @Inject(method = "createAggregationOnWorking$lambda$4", at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhanced$checkWorld(IRecipeLogicMachine logic, CallbackInfoReturnable<Boolean> cir) {
        if (!CreateAggregation.enabled()) return;
        var machine = (WorkableMultiblockMachine) logic;
        var recipe = logic.getRecipeLogic().getLastRecipe();
        // The display recipe must never enter ADD's progress-19 command block conversion.
        if (recipe != null && recipe.data.getBoolean(CreateAggregation.PREVIEW)) {
            cir.setReturnValue(machine.isFormed());
            return;
        }
        var level = machine.getLevel();
        if (!CreateAggregation.canWork(level) || !machine.isFormed()
                || !level.isLoaded(CreateAggregation.workCell(machine))) cir.setReturnValue(false);
    }

    @Redirect(method = "createAggregationOnWorking$lambda$4", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;offset(III)Lnet/minecraft/core/BlockPos;", remap = true), require = 1, allow = 1)
    private static BlockPos enhanced$workCell(BlockPos controller, int x, int y, int z, IRecipeLogicMachine logic) {
        return CreateAggregation.enabled() ? CreateAggregation.workCell((WorkableMultiblockMachine) logic) : controller.offset(x, y, z);
    }

    @Redirect(method = "createAggregationOnWorking$lambda$4", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",
            remap = true), require = 2, allow = 2)
    private static boolean enhanced$markOutput(Level level, BlockPos pos, BlockState output, IRecipeLogicMachine logic) {
        if (!CreateAggregation.enabled()) return level.setBlockAndUpdate(pos, output);
        return CreateAggregation.place(level, pos, output, ((WorkableMultiblockMachine) logic).getPos());
    }
}

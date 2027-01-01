package com.gtl.enhancedcore.mixin.lgc;
import com.gtl.enhancedcore.common.lgc.Lgc1Shared;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(targets="com.gtl.enhancedcore.common.performance.TerminalDismantleTasks$Job",remap=false)
public abstract class Lgc1DismantleMixin {
 @Shadow @Final private IMultiController controller;
 @Shadow @Final private ServerLevel level;
 @Shadow @Final private net.minecraft.core.Direction facing;
 @Inject(method="remove",at=@At("HEAD"),cancellable=true,require=1)
 private void lgc$protectNeighbor(BlockPos pos,BlockState state,CallbackInfoReturnable<Boolean> cir){
  if(Lgc1Shared.preserve(controller.self(),level,pos,facing))cir.setReturnValue(false);
 }
}

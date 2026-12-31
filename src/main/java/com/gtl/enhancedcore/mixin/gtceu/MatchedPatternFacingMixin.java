package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gtl.enhancedcore.common.structure.FormedFacing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlockPattern.class, remap = false, priority = 900)
public abstract class MatchedPatternFacingMixin {
    // Patterns can be shared. Keep the result on this attempt until GT commits the formation.
    @Inject(method = "checkPatternAt(Lcom/gregtechceu/gtceu/api/pattern/MultiblockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/core/Direction;ZZ)Z",
            at = @At("RETURN"), require = 1)
    private void enhancedcore$captureFront(MultiblockState state, BlockPos origin, Direction front, Direction up,
                                           boolean flipped, boolean save, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && !state.world.isClientSide && origin.equals(state.controllerPos)
                && state.lastController != null && !state.lastController.hasFrontFacing()) {
            state.getMatchContext().set(FormedFacing.KEY, front);
        }
    }
}

package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The installed ADD scheduler enumerates the paid bitset and has passed onWorking before this invocation. */
@Mixin(targets = "com.gtladd.gtladditions.api.machine.logic.concurrent.ConcurrentRecipeEngine", remap = false)
public abstract class Spq4ConcurrentPresentationMixin {
    @Shadow public abstract RecipeLogic getLogic();

    @Inject(method = "serverTick()Z", at = @At(value = "INVOKE",
            target = "Lcom/gtladd/gtladditions/api/machine/logic/concurrent/ConcurrentProcess;setProgress$gtladditions(I)V",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void enhanced$observePaidSpq4Advance(CallbackInfoReturnable<Boolean> ci) {
        Spq4Presentation.paidAdvance(getLogic().getMachine());
    }

    @Inject(method = "interrupt()V", at = @At("RETURN"), require = 1)
    private void enhanced$clearSpq4OnInterrupt(CallbackInfo ci) {
        Spq4Presentation.stop(getLogic().getMachine());
    }
}

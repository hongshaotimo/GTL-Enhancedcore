package com.gtl.enhancedcore.mixin.gtladditions;

import com.gtladd.gtladditions.common.machine.CloudOpticalDataMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CloudOpticalDataMachine.class, remap = false)
public abstract class CloudOpticalDataCountMixin {
    @Shadow public abstract boolean isRemote();

    // ADD counts the machine itself, so zero can only mean "not counted yet".
    @Unique private long enhancedcore$dataCount;

    // Already called by the import inventory's listener and on server load.
    @Inject(method = "markRecipesDirty()V", at = @At("HEAD"), require = 1)
    private void enhancedcore$invalidateCount(CallbackInfo ci) {
        enhancedcore$dataCount = 0;
    }

    @Inject(method = "getDataCount()J", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$reuseCount(CallbackInfoReturnable<Long> cir) {
        if (enhancedcore$dataCount != 0) cir.setReturnValue(enhancedcore$dataCount);
    }

    @Inject(method = "getDataCount()J", at = @At("RETURN"), require = 1)
    private void enhancedcore$rememberCount(CallbackInfoReturnable<Long> cir) {
        // Leave client-side reads live: slot synchronization need not use the server listener.
        if (!isRemote()) enhancedcore$dataCount = cir.getReturnValueJ();
    }
}

package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import org.gtlcore.gtlcore.api.machine.computation.ComputationNetwork;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ComputationNetwork.class, remap = false)
abstract class ComputationClientUnloadMixin {
    @Inject(method = "forget", at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhanced$ignoreClientMachine(Object consumer, CallbackInfo ci) {
        // A client copy never owns a server reservation. In singleplayer runtime() would otherwise
        // advance the live server scheduler from the render thread while unloading client chunks.
        if (consumer instanceof MetaMachine machine && machine.isRemote()) ci.cancel();
    }
}

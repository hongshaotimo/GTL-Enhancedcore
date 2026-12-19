package com.gtl.enhancedcore.mixin.gtlcore.client;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gtl.enhancedcore.client.preview.PreviewGeometry;
import org.gtlcore.gtlcore.client.preview.PreviewShapeCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PreviewShapeCache.class, remap = false)
public abstract class PreviewGeometryCacheMixin {
    @Inject(method = "invalidate", at = @At("HEAD"), require = 1)
    private static void enhanced$forgetGeometry(MultiblockMachineDefinition definition, CallbackInfo ci) {
        PreviewGeometry.invalidate(definition);
    }

    @Inject(method = "clear", at = @At("HEAD"), require = 1)
    private static void enhanced$clearGeometry(CallbackInfo ci) {
        PreviewGeometry.invalidate(null);
    }
}

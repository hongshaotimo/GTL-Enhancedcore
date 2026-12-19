package com.gtl.enhancedcore.mixin.gtlcore.client;

import com.gtl.enhancedcore.client.preview.PreviewGeometry;
import org.gtlcore.gtlcore.client.preview.PreviewLifecycle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PreviewLifecycle.class, remap = false)
public abstract class PreviewGeometryReloadMixin {
    @Inject(method = "beginReload", at = @At("HEAD"), require = 1)
    private static void enhanced$invalidateReloadedShapes(CallbackInfo ci) {
        PreviewGeometry.invalidate(null);
    }
}

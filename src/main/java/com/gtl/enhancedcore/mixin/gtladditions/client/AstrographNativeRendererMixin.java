package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.common.structure.AstrographShell;
import com.gtladd.gtladditions.client.render.machine.ArcanicAstrographRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ArcanicAstrographRender.class, remap = false)
public abstract class AstrographNativeRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$aa1UseFormedPass(CallbackInfo ci) {
        if (AstrographShell.enabled()) ci.cancel();
    }
}

package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.common.structure.ThroneHooks;
import com.gtladd.gtladditions.client.render.machine.ForgeOfAntichristRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ForgeOfAntichristRenderer.class, remap = false)
public abstract class ThroneNativeRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$fa1NoOldBeams(CallbackInfo ci) {
        if (ThroneHooks.enabled()) ci.cancel();
    }
}

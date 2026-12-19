package com.gtl.enhancedcore.mixin.performance.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** RenderPulse 3.0 presets re-enable HUD capture. The invert crosshair needs the live scene
 * as its blend destination, and animated overlays such as Jade must render every frame. */
@Pseudo
@Mixin(targets = "com.renderpulse.client.hud.GpuHudCache", remap = false)
public abstract class RenderPulseHudCacheMixin {
    @Inject(method = "isActive(Lnet/minecraft/client/Minecraft;)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$useLiveHud(Minecraft minecraft, CallbackInfoReturnable<Boolean> result) {
        result.setReturnValue(false);
    }
}

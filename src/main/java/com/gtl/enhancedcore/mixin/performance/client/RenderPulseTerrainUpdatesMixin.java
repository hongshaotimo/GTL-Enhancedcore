package com.gtl.enhancedcore.mixin.performance.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** RenderPulse 3.0.0 cancels scheduleRebuild before Embeddium invalidates its section snapshot.
 * Its retry requires a frame without a client tick. Let Embeddium merge its own pending rebuilds;
 * upload pacing and the vanilla renderer's settings are independent. */
@Pseudo
@Mixin(targets = "com.renderpulse.client.FrameBudgetTracker", remap = false)
public abstract class RenderPulseTerrainUpdatesMixin {
    @Shadow private static boolean embeddiumPresent;

    @ModifyReturnValue(method = "isCachedCoalesceEnabled()Z", at = @At("RETURN"), require = 1)
    private static boolean enhancedcore$useNativeTerrainUpdates(boolean enabled) {
        return enabled && !embeddiumPresent;
    }
}

package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.afterlight.Afterlight;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Skip only the invisible 3D scene. Keep ticking, input, GUI projection and the main target intact. */
@Mixin(GameRenderer.class)
abstract class AfterlightWorldMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private boolean enhancedcore$afterlightScene(boolean renderLevel) {
        return renderLevel && !Afterlight.coversWorld();
    }
}

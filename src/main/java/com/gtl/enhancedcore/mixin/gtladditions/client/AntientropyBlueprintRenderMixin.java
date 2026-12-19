package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtladd.gtladditions.client.render.machine.AntientropyCondensationRenderer;
import com.gtladd.gtladditions.client.render.machine.SpaceOreProcessorRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The native core scene replaces captured blocks; the restored blueprint keeps its real blocks. */
@Mixin(value = {AntientropyCondensationRenderer.class, SpaceOreProcessorRenderer.class}, remap = false)
public abstract class AntientropyBlueprintRenderMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$keepPhysicalCore(CallbackInfo ci) {
        ci.cancel();
    }
}

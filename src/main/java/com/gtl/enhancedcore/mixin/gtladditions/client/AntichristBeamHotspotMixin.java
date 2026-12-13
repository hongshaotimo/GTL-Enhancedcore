package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.client.gtladditions.AntichristBeamSupport;
import com.gtl.enhancedcore.client.gtladditions.AntichristBeamSupport.Segments;
import com.gtladd.gtladditions.client.render.IndexedEffectVertexBuffer;
import com.gtladd.gtladditions.client.render.machine.antichrist.AntichristBeamRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AntichristBeamRenderer.class, remap = false)
public abstract class AntichristBeamHotspotMixin {
    @Unique private static final String enhancedcore$SEGMENTS = "(FFLcom/gtladd/gtladditions/client/render/machine/antichrist/AntichristBeamRenderer$SegmentBuffer;)V";
    @Unique private static final Segments enhancedcore$SOFT = new Segments();
    @Unique private static final Segments enhancedcore$INTENSE = new Segments();

    @Inject(method = "writeSoftBeamSegments" + enhancedcore$SEGMENTS, at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$reuseSoft(float radius, float alpha, @Coerce Object buffer, CallbackInfo ci) {
        if (enhancedcore$SOFT.restore(radius, alpha, buffer)) ci.cancel();
    }

    @Inject(method = "writeSoftBeamSegments" + enhancedcore$SEGMENTS, at = @At("RETURN"), require = 1)
    private void enhancedcore$rememberSoft(float radius, float alpha, @Coerce Object buffer, CallbackInfo ci) {
        enhancedcore$SOFT.capture(radius, alpha, buffer);
    }

    @Inject(method = "writeIntenseBeamSegments" + enhancedcore$SEGMENTS, at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$reuseIntense(float radius, float alpha, @Coerce Object buffer, CallbackInfo ci) {
        if (enhancedcore$INTENSE.restore(radius, alpha, buffer)) ci.cancel();
    }

    @Inject(method = "writeIntenseBeamSegments" + enhancedcore$SEGMENTS, at = @At("RETURN"), require = 1)
    private void enhancedcore$rememberIntense(float radius, float alpha, @Coerce Object buffer, CallbackInfo ci) {
        enhancedcore$INTENSE.capture(radius, alpha, buffer);
    }

    // Replace access to the Kotlin Lazy delegates, which cannot be reset after closing their VBOs.
    @Inject(method = "getBeamBuffer()Lcom/gtladd/gtladditions/client/render/IndexedEffectVertexBuffer;",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$beamBuffer(CallbackInfoReturnable<IndexedEffectVertexBuffer> cir) {
        cir.setReturnValue(AntichristBeamSupport.beamBuffer());
    }

    @Inject(method = "getBeamLayerBuffer()Lcom/gtladd/gtladditions/client/render/IndexedEffectVertexBuffer;",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$layerBuffer(CallbackInfoReturnable<IndexedEffectVertexBuffer> cir) {
        cir.setReturnValue(AntichristBeamSupport.layerBuffer());
    }
}

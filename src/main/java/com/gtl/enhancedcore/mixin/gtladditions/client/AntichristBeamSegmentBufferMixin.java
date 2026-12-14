package com.gtl.enhancedcore.mixin.gtladditions.client;

import com.gtl.enhancedcore.client.gtladditions.AntichristBeamSupport.SegmentBufferAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "com.gtladd.gtladditions.client.render.machine.antichrist.AntichristBeamRenderer$SegmentBuffer",
        remap = false)
public abstract class AntichristBeamSegmentBufferMixin implements SegmentBufferAccess {
    @Shadow @Final private float[] values;
    @Shadow private int endpointCount;

    @Override
    public int enhancedcore$copyEndpoints(float[] destination) {
        System.arraycopy(values, 0, destination, 0, values.length);
        return endpointCount;
    }

    @Override
    public void enhancedcore$restoreEndpoints(float[] source, int count) {
        System.arraycopy(source, 0, values, 0, values.length);
        endpointCount = count;
    }
}

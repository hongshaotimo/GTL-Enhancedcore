package com.gtl.enhancedcore.client.gtladditions;

import com.gtladd.gtladditions.client.render.IndexedEffectVertexBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "gtl_enhancedcore", value = Dist.CLIENT)
public final class AntichristBeamSupport {
    private static IndexedEffectVertexBuffer beam;
    private static IndexedEffectVertexBuffer layers;

    private AntichristBeamSupport() {}

    public static IndexedEffectVertexBuffer beamBuffer() {
        if (beam == null) beam = new IndexedEffectVertexBuffer();
        return beam;
    }

    public static IndexedEffectVertexBuffer layerBuffer() {
        if (layers == null) layers = new IndexedEffectVertexBuffer();
        return layers;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        release();
    }

    @SubscribeEvent
    public static void onGameShutdown(GameShuttingDownEvent event) {
        release();
    }

    private static void release() {
        if (RenderSystem.isOnRenderThread()) closeBuffers();
        else RenderSystem.recordRenderCall(AntichristBeamSupport::closeBuffers);
    }

    private static void closeBuffers() {
        if (beam != null) {
            beam.close();
            beam = null;
        }
        if (layers != null) {
            layers.close();
            layers = null;
        }
    }

    public interface SegmentBufferAccess {
        int enhancedcore$copyEndpoints(float[] destination);
        void enhancedcore$restoreEndpoints(float[] source, int count);
    }

    /** One exact snapshot per beam pass; the bounds scratch buffer is overwritten between passes. */
    public static final class Segments {
        private final float[] endpoints = new float[(10 + 1) * 3]; // ADD MAX_SEGMENTS + final endpoint
        private int count;
        private int radiusBits;
        private int alphaBits;

        public boolean restore(float radius, float alpha, Object buffer) {
            if (count == 0 || radiusBits != Float.floatToRawIntBits(radius)
                    || alphaBits != Float.floatToRawIntBits(alpha)) return false;
            ((SegmentBufferAccess) buffer).enhancedcore$restoreEndpoints(endpoints, count);
            return true;
        }

        public void capture(float radius, float alpha, Object buffer) {
            radiusBits = Float.floatToRawIntBits(radius);
            alphaBits = Float.floatToRawIntBits(alpha);
            count = ((SegmentBufferAccess) buffer).enhancedcore$copyEndpoints(endpoints);
        }
    }
}

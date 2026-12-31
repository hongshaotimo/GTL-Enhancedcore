package com.gtl.enhancedcore.client.plot;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A transient client-side marker; independent of chunk and block entity rendering. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class CampusArrivalBeam {
    private static final long DURATION_MS = 8_000;
    private static final float[] COLOR = {0.3f, 1.0f, 0.85f};
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(256));
    private static Marker active;

    private record Marker(ClientLevel level, BlockPos controller, int startY, long expiresAt) {}

    private CampusArrivalBeam() {}

    public static void receive(ResourceLocation dimension, int floorY, BlockPos controller) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(dimension)) return;
        // Elevated controllers still need a visible guide at the player's arrival height.
        active = controller == null ? null : new Marker(level, controller, Math.min(floorY, controller.getY()),
                Util.getMillis() + DURATION_MS);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        Marker marker = active;
        if (marker == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (marker.level != Minecraft.getInstance().level || Util.getMillis() >= marker.expiresAt) {
            active = null;
            return;
        }
        var camera = event.getCamera().getPosition();
        var pos = marker.controller;
        var pose = event.getPoseStack();
        pose.pushPose();
        // The vanilla beam renderer adds 0.5 to X/Z itself to center on the block.
        // At close range a full beam would hide both the face and the ghost label.
        int startY = pos.closerToCenterThan(camera, 8) ? pos.getY() + 2 : marker.startY;
        pose.translate(pos.getX() - camera.x, startY - camera.y, pos.getZ() - camera.z);
        BeaconRenderer.renderBeaconBeam(pose, BUFFERS, BeaconRenderer.BEAM_LOCATION, event.getPartialTick(),
                1.0f, marker.level.getGameTime(), 0, BeaconRenderer.MAX_RENDER_Y, COLOR, 0.2f, 0.25f);
        pose.popPose();
        BUFFERS.endBatch();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level && active != null && active.level == level) active = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        active = null;
    }
}

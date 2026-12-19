package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Camera.class)
public abstract class AstralFlightCameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Shadow private double getMaxZoom(double distance) { throw new AssertionError(); }

    @Redirect(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(D)D"))
    private double gtl_enhancedcore$frameFlightFromBehind(Camera camera, double distance, BlockGetter level,
                                                         Entity entity, boolean detached, boolean mirrored, float partialTick) {
        if (mirrored || !(entity instanceof LocalPlayer player) || player != Minecraft.getInstance().player) {
            return getMaxZoom(distance);
        }
        float progress = AstralFlightVisuals.poseProgress(player, partialTick);
        float open=com.gtl.enhancedcore.client.item.AstralWingLayer.cameraOpen(player,partialTick);
        if (progress > 0F || open > .0001F) {
            // Change the pivot before the vanilla obstruction test, without changing player aim or FOV.
            var pivot = camera.getPosition();
            setPosition(pivot.x, pivot.y - 0.62 * progress - .27 * open * (1F - progress), pivot.z);
            float pitch = camera.getXRot();
            float lift = 16F * (1F - Mth.clamp((Math.abs(pitch) - 55F) / 30F, 0F, 1F));
            setRotation(camera.getYRot(), pitch + lift * progress);
            distance += 1.35 * Math.max(open,progress) - .10 * progress;
        }
        return getMaxZoom(distance);
    }
}

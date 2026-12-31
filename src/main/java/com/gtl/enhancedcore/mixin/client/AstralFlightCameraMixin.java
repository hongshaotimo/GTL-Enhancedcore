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
    private double gtl_enhancedcore$frameFlight(Camera camera, double distance, BlockGetter level,
                                                         Entity entity, boolean detached, boolean mirrored, float partialTick) {
        if (!(entity instanceof LocalPlayer player) || player != Minecraft.getInstance().player) {
            return getMaxZoom(distance);
        }
        var motion = AstralFlightVisuals.sample(player, partialTick);
        double open = motion.level();
        if (open > 0.) {
            // Follow the chest, never the beat. Short hops stay at the normal camera distance.
            double glide = motion.stream();
            var pivot = camera.getPosition();
            setPosition(pivot.x, pivot.y + (.23-.29*glide)*open, pivot.z);
            var mc=Minecraft.getInstance();
            float ratio=(float)mc.getWindow().getWidth()/Math.max(1,mc.getWindow().getHeight());
            double halfHeight=Math.tan(mc.options.fov().get()*Math.PI/360.);
            double fit=Math.max(4.69/Mth.clamp(ratio,1.05F,1.85F), 2.88)/halfHeight;
            if (mirrored) {
                distance += open*Mth.clamp(fit-3.83,.33,4.4);
            } else {
                float pitch = camera.getXRot();
                float lift = 5.85F * (1F - Mth.clamp((Math.abs(pitch) - 55F) / 30F, 0F, 1F));
                setRotation(camera.getYRot(), pitch + lift*(float)(glide*open));
                distance += open*Mth.clamp(fit-2.52+.32*glide,1.58,5.1);
            }
        }
        return getMaxZoom(distance);
    }
}

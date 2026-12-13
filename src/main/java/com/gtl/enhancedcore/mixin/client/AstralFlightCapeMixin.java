package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(CapeLayer.class)
public abstract class AstralFlightCapeMixin {
    @Redirect(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/math/Axis;rotationDegrees(F)Lorg/joml/Quaternionf;"),
            require = 3)
    private Quaternionf gtl_enhancedcore$steadyFlightCape(Axis axis, float degrees, PoseStack poses,
                                                        MultiBufferSource buffers, int light, AbstractClientPlayer player,
                                                        float walk, float walkAmount, float partialTick, float age,
                                                        float headYaw, float headPitch) {
        float progress = AstralFlightVisuals.poseProgress(player, partialTick);
        if (progress <= 0F) return axis.rotationDegrees(degrees);
        float flightAngle = axis == Axis.XP ? 12F : axis == Axis.YP ? 180F : 0F;
        return axis.rotationDegrees(AstralFlightVisuals.capeAngle(degrees, flightAngle, progress));
    }
}

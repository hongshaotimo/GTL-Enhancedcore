package com.gtl.enhancedcore.mixin.client;

import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
public abstract class AstralFlightRendererMixin {
    @Inject(method = "setupRotations", at = @At("TAIL"))
    private void gtl_enhancedcore$tiltWholePlayer(AbstractClientPlayer player, PoseStack poses,
                                                  float ageInTicks, float bodyYaw, float partialTick,
                                                  CallbackInfo callback) {
        var motion = AstralFlightVisuals.sample(player, partialTick);
        if (motion.level() == 0 && motion.pitch() == 0 && motion.roll() == 0 && motion.yaw() == 0) return;
        // Rotate around the chest, keeping the shoulder sockets near the centre of lift.
        poses.translate(0., 1.04 + motion.heave(), 0.);
        poses.mulPose(Axis.YP.rotationDegrees((float)-motion.yaw()));
        poses.mulPose(Axis.ZP.rotationDegrees((float)motion.roll()));
        poses.mulPose(Axis.XP.rotationDegrees((float)motion.pitch()));
        poses.translate(0., -1.04, 0.);
    }
}

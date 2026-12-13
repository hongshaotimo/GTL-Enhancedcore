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
        float pitch = AstralFlightVisuals.pitchDegrees(player, partialTick);
        if (pitch != 0F) poses.mulPose(Axis.XP.rotationDegrees(pitch));
    }
}

package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.item.AstralWings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import com.gtl.enhancedcore.client.renderer.OrbitalRenderer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AstralWingLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final int TRAIL_LANES = 2;

    private AstralWingLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    @SubscribeEvent
    public static void addWings(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new AstralWingLayer(renderer));
            }
        }
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float walkPosition, float walkAmount, float partialTick, float age, float headYaw, float headPitch) {
        if (player.isInvisible() || player.isSpectator() || !AstralWings.isEquipped(player)) {
            return;
        }

        if (player.isFallFlying() || !player.isAlive() || player.isSleeping()) return;
        var motion = AstralFlightVisuals.sample(player, partialTick);
        var wings = new AstralFlightRig.Wings(motion);
        poses.pushPose();
        try {
            // Keep the actual animated body transform for the trail root, including crouch and arm poses.
            var body = new PoseStack();
            getParentModel().body.translateAndRotate(body);
            getParentModel().body.translateAndRotate(poses);
            poses.scale(1,-1,1);
            var view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poses.last().pose());
            var worldNormal = new Matrix3f().rotationY((180f-Mth.rotLerp(partialTick,player.yBodyRotO,player.yBodyRot)-(float)motion.yaw())*Mth.DEG_TO_RAD)
                    .rotateZ((float)motion.roll()*Mth.DEG_TO_RAD)
                    .rotateX((float)motion.pitch()*Mth.DEG_TO_RAD)
                    .scale(-1,-1,1).mul(new Matrix3f(body.last().pose())).scale(1,-1,1);
            float exposure = .58f + .42f*Math.max(LightTexture.block(light),LightTexture.sky(light))/15f;
            AstralWingTrails.capture(player, poses.last().pose(), wings);
            OrbitalRenderer.wings(view, worldNormal, wings, exposure);
        } finally { poses.popPose(); }
    }

    public static float cameraOpen(AbstractClientPlayer player, float partialTick) {
        return (float)AstralFlightVisuals.sample(player, partialTick).open();
    }
}

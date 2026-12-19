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

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AstralWingLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final int TRAIL_LANES = 2;
    private static final Map<AbstractClientPlayer, WingPose> WING_POSES = new WeakHashMap<>();

    record Flight(float age, float open, float boost, float bank, float rise, float speed) {
        AstralFlightRig.Pose pose(int side, int part) {
            return AstralFlightRig.sample(side,part,age,open,boost,bank,rise,speed);
        }
    }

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
            WING_POSES.remove(player);
            return;
        }

        if (player.isFallFlying() || !player.isAlive()) return;
        var motion = flight(player,partialTick);
        poses.pushPose();
        try {
            // Keep the actual animated body transform for the trail root, including crouch and arm poses.
            var body = new PoseStack();
            getParentModel().body.translateAndRotate(body);
            getParentModel().body.translateAndRotate(poses);
            poses.scale(1,-1,1);
            var view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poses.last().pose());
            var worldNormal = new Matrix3f().rotationY((180f-Mth.rotLerp(partialTick,player.yBodyRotO,player.yBodyRot))*Mth.DEG_TO_RAD)
                    .rotateX(AstralFlightVisuals.pitchDegrees(player,partialTick)*Mth.DEG_TO_RAD)
                    .scale(-1,-1,1).mul(new Matrix3f(body.last().pose())).scale(1,-1,1);
            float exposure = .58f + .42f*Math.max(LightTexture.block(light),LightTexture.sky(light))/15f;
            AstralWingTrails.capture(player, poses.last().pose(), motion);
            OrbitalRenderer.wings(view,worldNormal,motion.age,motion.open,motion.boost,motion.bank,motion.rise,motion.speed,exposure);
        } finally { poses.popPose(); }
    }

    static Flight flight(AbstractClientPlayer player, float partial) {
        float open=openAmount(player,partial);
        var pose=WING_POSES.get(player);
        pose.motion(player);
        return new Flight(player.tickCount+partial,open,AstralFlightVisuals.poseProgress(player,partial),
                Mth.lerp(partial,pose.prevBank,pose.bank),Mth.lerp(partial,pose.prevRise,pose.rise),Mth.lerp(partial,pose.prevSpeed,pose.speed));
    }

    public static float cameraOpen(AbstractClientPlayer player, float partialTick) {
        if (!AstralWings.isEquipped(player) || player.isInvisible() || player.isSpectator()
                || player.isFallFlying() || !player.isAlive()) return 0F;
        return openAmount(player, partialTick);
    }

    static float openAmount(AbstractClientPlayer player, float partialTick) {
        boolean airborne = !player.isPassenger() && !player.isVisuallySwimming() && !player.isAutoSpinAttack()
                && (player.getAbilities().flying || !player.onGround());
        float pose = WING_POSES.computeIfAbsent(player, ignored -> new WingPose())
                .sample(player.tickCount, partialTick, airborne);
        return pose * pose * (3F - 2F * pose);
    }

    private static final class WingPose {
        private int tick = Integer.MIN_VALUE;
        private float previous;
        private float current;
        private int motionTick = -1;
        private float prevBank, bank, prevRise, rise, prevSpeed, speed;

        void motion(AbstractClientPlayer player) {
            if (player.tickCount==motionTick) return;
            motionTick=player.tickCount;
            prevBank=bank; prevRise=rise; prevSpeed=speed;
            double dx=player.getX()-player.xo, dy=player.getY()-player.yo, dz=player.getZ()-player.zo;
            if (dx*dx+dy*dy+dz*dz>32*32) dx=dy=dz=0;
            bank=Mth.lerp(.38f,bank,Mth.clamp(Mth.wrapDegrees(player.getYRot()-player.yRotO)/12f,-1,1));
            rise=Mth.lerp(.38f,rise,Mth.clamp((float)dy/.45f,-1,1));
            speed=Mth.lerp(.38f,speed,Mth.clamp((float)Math.hypot(dx,dz)/.9f,0,1));
        }


        float sample(int now, float partialTick, boolean airborne) {
            float target = airborne ? 1F : 0F;
            if (tick == Integer.MIN_VALUE || now < tick) {
                current = previous = target;
            } else if (tick != now) {
                previous = Mth.lerp(Math.min(1F, (now - tick - 1) * 0.19F), current, target);
                current = Mth.lerp(0.19F, previous, target);
            }
            tick = now;
            return Mth.lerp(partialTick, previous, current);
        }
    }
}

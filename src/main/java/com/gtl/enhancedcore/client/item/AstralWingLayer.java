package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.item.AstralWings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.List;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AstralWingLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    static final int TRAIL_LANES = 7;
    private static final ResourceLocation SURFACE =
            new ResourceLocation(GTLEnhancedcore.MOD_ID, "textures/entity/astral_surface.png");
    private static final RenderType SOLID = RenderType.entityCutoutNoCull(SURFACE);
    static final RenderType GLOW = RenderType.entityTranslucentEmissive(SURFACE, false);
    private static final AstralWingHardware HARDWARE = AstralWingHardware.bake();
    private static final AstralWingGeometry WING = AstralWingGeometry.bake(true);
    private static final int OVERLAY = OverlayTexture.NO_OVERLAY;
    private static final Map<AbstractClientPlayer, WingPose> WING_POSES = new WeakHashMap<>();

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

        float open = openAmount(player, partialTick);
        float flight = AstralFlightVisuals.poseProgress(player, partialTick);
        poses.pushPose();
        getParentModel().body.translateAndRotate(poses);
        VertexConsumer solid = buffers.getBuffer(SOLID);
        int fill = LightTexture.pack(Math.max(5, LightTexture.block(light)), LightTexture.sky(light));
        HARDWARE.chassis().render(poses.last(), solid, fill, OVERLAY);
        for (int side = -1; side <= 1; side += 2) {
            poses.pushPose();
            poseWing(poses, side, open, age, flight);
            WING.shell().render(poses.last(), solid, LightTexture.FULL_BRIGHT, OVERLAY);
            WING.veins().render(poses.last(), solid, LightTexture.FULL_BRIGHT, OVERLAY);
            for (int i = 0; i < WING.primaries().size(); i++) {
                var feather = WING.primaries().get(i);
                poses.pushPose();
                posePrimary(poses, feather, i, side, open, age, flight);
                feather.shell().render(poses.last(), solid, LightTexture.FULL_BRIGHT, OVERLAY);
                feather.veins().render(poses.last(), solid, LightTexture.FULL_BRIGHT, OVERLAY);
                poses.popPose();
            }
            poses.popPose();
        }

        VertexConsumer glow = buffers.getBuffer(GLOW);
        HARDWARE.lights().render(poses.last(), glow, LightTexture.FULL_BRIGHT, OVERLAY);
        poses.pushPose();
        poses.translate(0F, AstralWingHardware.ROTOR_Y / 16F, AstralWingHardware.ROTOR_Z / 16F);
        poses.mulPose(Axis.ZP.rotationDegrees(24F + 9F * flight));
        HARDWARE.rotor().render(poses.last(), glow, LightTexture.FULL_BRIGHT, OVERLAY);
        poses.popPose();
        poses.popPose();
    }

    static float openAmount(AbstractClientPlayer player, float partialTick) {
        boolean airborne = player.getAbilities().flying || (!player.onGround() && !player.isPassenger());
        float pose = WING_POSES.computeIfAbsent(player, ignored -> new WingPose())
                .sample(player.tickCount, partialTick, airborne);
        return pose * pose * (3F - 2F * pose);
    }

    static List<AstralWingGeometry.Primary> primaries() {
        return WING.primaries();
    }

    static void poseWing(PoseStack poses, int side, float open, float age, float flight) {
        float oscillation = age * 0.145F + side * 0.16F;
        float sweep = Mth.lerp(open, 57F, 6F) + 7F * flight
                + Mth.sin(oscillation) * Mth.lerp(open, 1.65F, Mth.lerp(flight, 5.4F, 1.15F));
        float roll = Mth.lerp(open, 24F, -1.4F) - 4F * flight
                + Mth.cos(oscillation) * Mth.lerp(open, 0.9F, Mth.lerp(flight, 3F, 0.65F));
        poses.translate(side * AstralWingHardware.PIVOT_X / 16F, AstralWingHardware.PIVOT_Y / 16F,
                AstralWingHardware.PIVOT_Z / 16F);
        poses.scale(side, Mth.lerp(open, 0.54F, 1F), 1F);
        poses.mulPose(Axis.XP.rotationDegrees(-15F * flight));
        poses.mulPose(Axis.YP.rotationDegrees(-sweep));
        poses.mulPose(Axis.ZP.rotationDegrees(roll));
        poses.scale(Mth.lerp(open, 0.79F, 1F), 1F, 1F);
    }

    static void posePrimary(PoseStack poses, AstralWingGeometry.Primary feather, int index, int side,
                            float open, float age, float flight) {
        float delay = index * 0.042F;
        float load = Mth.clamp(((float) Math.sqrt(flight) - delay) / (1F - delay), 0F, 1F);
        load = load * load * (3F - 2F * load);
        float breathe = Mth.sin(age * 0.16F - index * 0.52F + side * 0.17F)
                * open * Mth.lerp(load, 1.2F, 0.24F);
        float spread = (index - 3.5F) * 0.82F * load;
        var root = feather.root();
        float x = root.x() / 16F;
        float y = root.y() / 16F;
        float z = root.z() / 16F;
        poses.translate(x, y, z);
        poses.mulPose(Axis.ZP.rotationDegrees(spread + breathe));
        poses.mulPose(Axis.YP.rotationDegrees(-spread * 0.56F));
        poses.translate(-x, -y, -z);
    }

    private static final class WingPose {
        private int tick = Integer.MIN_VALUE;
        private float previous;
        private float current;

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

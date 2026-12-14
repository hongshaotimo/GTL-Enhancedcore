package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.item.AstralBoostState;
import com.gtl.enhancedcore.common.item.AstralWings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class AstralWingTrails {
    private static final int LIFETIME = 24;
    private static final int FADE_OUT_TICKS = 5;
    private static final int LANES = AstralWingLayer.TRAIL_LANES;
    private static final double MAX_LENGTH = 76;
    private static final double ROOT_RAMP = 0.70;
    private static final double MIN_STEP = 0.035;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Map<AbstractClientPlayer, Track> TRACKS = new HashMap<>();
    private static ClientLevel level;

    private AstralWingTrails() {}

    @SubscribeEvent
    public static void sample(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (level != mc.level) {
            TRACKS.clear();
            level = mc.level;
        }
        if (mc.isPaused()) return;
        AstralFlightVisuals.tick(mc);
        if (level == null) return;
        TRACKS.entrySet().removeIf(entry -> {
            var player = entry.getKey();
            return !canRender(player) || (!AstralFlightVisuals.isBoosting(player) && entry.getValue().stop(player.tickCount));
        });
        for (AbstractClientPlayer player : level.players()) {
            if (canRender(player) && AstralFlightVisuals.isBoosting(player)) {
                TRACKS.computeIfAbsent(player, ignored -> new Track()).sample(player);
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || TRACKS.isEmpty()
                || level != mc.level) return;
        Vec3 camera = event.getCamera().getPosition();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        boolean rearView = mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK;
        float partialTick = event.getPartialTick();
        Matrix4f matrix = event.getPoseStack().last().pose();
        VertexConsumer buffer = null;
        for (var entry : TRACKS.entrySet()) {
            AbstractClientPlayer player = entry.getKey();
            if ((firstPerson && player == event.getCamera().getEntity()) || !canRender(player)) continue;
            Track track = entry.getValue();
            List<Sample> history = track.points;
            if (history.size() < 2) continue;
            Sample latest = history.get(history.size() - 1);
            double cameraDistance = latest.center().distanceToSqr(camera);
            if (cameraDistance > 160 * 160) continue;
            double time = player.tickCount - 1 + (double) partialTick;
            Sample head = track.stopping ? latest : new Sample(time, player.getPosition(partialTick),
                    tips(player, partialTick), latest.speed());
            float fade = track.stopping ? smoothStep(1F - (float) (time - track.stoppedAt) / FADE_OUT_TICKS) : 1F;
            if (fade <= 0F) continue;
            boolean softenForeground = rearView && player == mc.player && player == event.getCamera().getEntity();
            // Keep this in the game's entity batch, including Oculus' translucent gbuffer pass.
            if (buffer == null) buffer = mc.renderBuffers().bufferSource().getBuffer(AstralWingLayer.GLOW);
            var primaries = AstralWingLayer.primaries();
            for (int wing = 0; wing < 2; wing++) {
                for (int lane = 0; lane < LANES; lane++) {
                    int tip = wing * LANES + lane;
                    ribbon(buffer, matrix, camera, history, head, tip, lane, wing,
                            primaries.get(lane).tip().argb(), cameraDistance > 40 * 40 ? 2 : 1, time, fade, softenForeground);
                }
            }
        }
    }

    private static boolean canRender(AbstractClientPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.isInvisible() && !player.isSpectator()
                && !player.isFallFlying() && AstralWings.isEquipped(player);
    }

    private static void ribbon(VertexConsumer buffer, Matrix4f matrix, Vec3 camera, List<Sample> points,
                               Sample head, int tip, int lane, int wing, int tint, int stride, double time, float fadeOut,
                               boolean softenForeground) {
        int index = points.size() - 2;
        Vec3 from = head.tips()[tip];
        double distance = 0;
        double limit = MAX_LENGTH - (lane % 3) * 3;
        float fade = fadeOut * smoothStep((float) (time - points.get(0).time() - lane * 0.18F) / 5F);
        Section start = null;
        for (; index >= 0; index -= stride) {
            Sample next = points.get(index);
            Vec3 end = next.tips()[tip];
            Vec3 step = end.subtract(from);
            double length = step.length();
            if (length < 0.005) continue;
            if (start == null) start = section(from, step, camera, time - head.time(), 0, limit, head.speed(), lane,
                    wing, tint, null, fade, softenForeground);
            if (distance < ROOT_RAMP && distance + length > ROOT_RAMP) {
                Section join = section(from.add(step.scale((ROOT_RAMP - distance) / length)), step, camera,
                        time - head.time(), ROOT_RAMP, limit, head.speed(), lane, wing, tint, start.across(), fade, softenForeground);
                strip(buffer, matrix, start, join);
                start = join;
            }
            double fraction = Math.min(1, (limit - distance) / length);
            distance += length * fraction;
            Vec3 tangent = index >= stride && fraction == 1 ? points.get(index - stride).tips()[tip].subtract(from) : step;
            if (tangent.lengthSqr() < 1E-6) tangent = step;
            Section finish = section(from.add(step.scale(fraction)), tangent, camera, time - next.time(),
                    distance, limit, next.speed(), lane, wing, tint, start.across(), fade, softenForeground);
            strip(buffer, matrix, start, finish);
            if (distance >= limit) break;
            from = end;
            start = finish;
        }
    }

    private static Section section(Vec3 point, Vec3 tangent, Vec3 camera, double ticks, double distance,
                                   double limit, float speed, int lane, int wing, int tint, Vec3 previousAcross, float strength,
                                   boolean softenForeground) {
        Vec3 direction = tangent.normalize();
        Vec3 across = ribbonAxis(direction, previousAcross);
        float age = Mth.clamp((float) (ticks / LIFETIME), 0F, 1F);
        float span = (float) (distance / limit);
        float fade = (1F - age * age) * (1F - span * span * span);
        float root = smoothStep((float) (distance / ROOT_RAMP));
        float width = (0.082F - lane * 0.0035F + speed * 0.020F)
                * (0.18F + 0.82F * fade) * (0.14F + 0.86F * root);
        Vec3 relative = point.subtract(camera);
        if (softenForeground) {
            float clearance = smoothStep((float) (relative.lengthSqr() - 2.25) / 25F);
            width *= Mth.lerp(clearance, 0.62F, 1F);
            strength *= Mth.lerp(clearance, 0.30F, 1F);
        }
        int edge = AstralMesh.blend(tint, wing == 0 ? 0xFFBC76FF : 0xFFF68AD6, Math.max(age, span) * 0.79F);
        int core = AstralMesh.blend(edge, 0xFFF4FEFF, 0.68F);
        return new Section(relative, across.scale(width), direction.cross(across).scale(width),
                edge, core, strength * fade * root * (0.82F - (lane == 0 ? 0.12F : 0F)));
    }

    private static float smoothStep(float progress) {
        float p = Mth.clamp(progress, 0F, 1F);
        return p * p * (3F - 2F * p);
    }

    private static Vec3 ribbonAxis(Vec3 direction, Vec3 previousAcross) {
        Vec3 across = direction.cross(UP);
        if (across.lengthSqr() < 0.04) {
            // Transport the preceding axis through near-vertical segments rather than switching at a pole.
            Vec3 reference = previousAcross == null ? EAST : previousAcross;
            Vec3 projected = reference.subtract(direction.scale(reference.dot(direction)));
            if (projected.lengthSqr() > 1E-6) across = projected;
        }
        Vec3 axis = across.normalize();
        return previousAcross != null && axis.dot(previousAcross) < 0 ? axis.reverse() : axis;
    }

    private static void strip(VertexConsumer buffer, Matrix4f matrix, Section from, Section to) {
        // Two world-space planes keep a visible profile at grazing angles, using four quads total.
        plane(buffer, matrix, from, to, from.across(), to.across());
        plane(buffer, matrix, from, to, from.secondAxis(), to.secondAxis());
    }

    private static void plane(VertexConsumer buffer, Matrix4f matrix, Section from, Section to,
                              Vec3 fromAxis, Vec3 toAxis) {
        for (int offset = -1; offset < 1; offset++) {
            vertex(buffer, matrix, from, fromAxis, offset);
            vertex(buffer, matrix, to, toAxis, offset);
            vertex(buffer, matrix, to, toAxis, offset + 1);
            vertex(buffer, matrix, from, fromAxis, offset + 1);
        }
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, Section section, Vec3 axis, int offset) {
        Vec3 p = section.center();
        int color = offset == 0 ? section.core() : section.edge();
        buffer.vertex(matrix, (float) (p.x + axis.x * offset), (float) (p.y + axis.y * offset),
                        (float) (p.z + axis.z * offset))
                .color((color >>> 16) & 255, (color >>> 8) & 255, color & 255, offset == 0 ? (int) (255 * section.alpha()) : 0)
                .uv(0.5F, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                .normal(0F, 1F, 0F).endVertex();
    }

    private static Vec3[] tips(AbstractClientPlayer player, float partialTick) {
        Vec3 center = player.getPosition(partialTick);
        float yaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        PoseStack poses = new PoseStack();
        // Match PlayerRenderer's flight tilt and model origin, then apply the authored hinge transforms.
        poses.mulPose(Axis.YP.rotationDegrees(180F - yaw));
        poses.mulPose(Axis.XP.rotationDegrees(AstralFlightVisuals.pitchDegrees(player, partialTick)));
        poses.scale(-0.9375F, -0.9375F, 0.9375F);
        poses.translate(0F, -1.501F, 0F);
        float open = AstralWingLayer.openAmount(player, partialTick);
        float flight = AstralFlightVisuals.poseProgress(player, partialTick);
        float age = player.tickCount + partialTick;
        var primaries = AstralWingLayer.primaries();
        Vec3[] tips = new Vec3[2 * LANES];
        Vector3f transformed = new Vector3f();
        int index = 0;
        for (int side = -1; side <= 1; side += 2) {
            poses.pushPose();
            AstralWingLayer.poseWing(poses, side, open, age, flight);
            for (int lane = 0; lane < LANES; lane++) {
                poses.pushPose();
                var feather = primaries.get(lane);
                AstralWingLayer.posePrimary(poses, feather, lane, side, open, age, flight);
                var tip = feather.tip();
                Matrix4f model = poses.last().pose();
                model.transformPosition(tip.x() / 16F, tip.y() / 16F, tip.z() / 16F, transformed);
                tips[index++] = center.add(transformed.x, transformed.y, transformed.z);
                poses.popPose();
            }
            poses.popPose();
        }
        return tips;
    }

    private static final class Track {
        final List<Sample> points = new ArrayList<>(LIFETIME + 1);
        boolean stopping;
        int stoppedAt;

        boolean stop(int now) {
            if (!stopping) {
                stopping = true;
                stoppedAt = now;
            }
            return now - stoppedAt > FADE_OUT_TICKS || points.size() < 2;
        }

        void sample(AbstractClientPlayer player) {
            if (stopping) {
                points.clear();
                stopping = false;
            }
            Vec3 center = player.position();
            int now = player.tickCount;
            double step = points.isEmpty() ? 0 : center.distanceTo(points.get(points.size() - 1).center());
            if (step > AstralBoostState.MAX_STEP) {
                points.clear();
                step = 0;
            }
            while (!points.isEmpty() && now - points.get(0).time() >= LIFETIME) points.remove(0);
            if (points.isEmpty() || step >= MIN_STEP) {
                points.add(new Sample(now, center, tips(player, 1F), Mth.clamp((float) step / 8F, 0F, 1F)));
            }
        }
    }

    private record Sample(double time, Vec3 center, Vec3[] tips, float speed) {}

    private record Section(Vec3 center, Vec3 across, Vec3 secondAxis, int edge, int core, float alpha) {}
}

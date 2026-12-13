package com.gtl.enhancedcore.client.builder;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.gtl.enhancedcore.common.builder.BuilderWire;
import com.gtladd.gtladditions.api.client.scene.*;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

import static com.gtl.enhancedcore.common.builder.BuilderMotion.*;

/** Only the positions orbit; UVs and upright block axes never change. No Minecraft entities. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BuilderVfx implements SceneProvider {
    private static final BuilderVfx INSTANCE = new BuilderVfx();
    private static final BuilderInstances BLOCKS = new BuilderInstances();
    private static final PartRenderer<BuilderInstances> SHOW = (ctx, parts) -> { for (var p : parts) p.getPayload().draw(ctx); };
    private static final PartRenderer<List<BuilderWire.Ghost>> PREVIEW = BuilderVfx::drawPreview;
    private static final IdentityHashMap<BuilderWindow, FieldView> FIELDS = new IdentityHashMap<>();
    private static MultiBufferSource.BufferSource modelsBuffer;
    private static BlockPos previewBuilder;
    private static List<BuilderWire.Ghost> ghosts = List.of();
    private static ProviderHandle provider;
    private final Matrix4f viewProjection = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final ArrayList<BuilderWindow> nearby = new ArrayList<>();
    private final Vector4f seed = new Vector4f(), model = new Vector4f();
    private final Long2IntOpenHashMap lightCells = new Long2IntOpenHashMap(2048);
    private final BlockPos.MutableBlockPos lightPos = new BlockPos.MutableBlockPos();
    private long lightEpoch = Long.MIN_VALUE;

    private static final class FieldView {
        final Field field;
        final float[] seeds;
        double clock = Double.NaN, lastFrame;
        FieldView(BuilderWire.Show show) {
            int n = show.count();
            var emitter = Vec3.atCenterOf(show.pos());
            field = new Field(show.form(), n, show.arrayX() - emitter.x, show.arrayY() - emitter.y, show.arrayZ() - emitter.z);
            seeds = new float[n * 4];
            var v = new Vector4f();
            for (int i = 0; i < n; i++) {
                field.seed(i, v);
                int j = i * 4; seeds[j] = v.x; seeds[j+1] = v.y; seeds[j+2] = v.z; seeds[j+3] = v.w;
            }
        }
        double time(BuilderWindow w, SceneFrame frame, long local) {
            var s = w.show();
            double render = frame.getRenderTicks();
            double target = s.stamp() - s.start() - 1d + Math.min(15, local - w.receivedTick() + frame.getPartialTick());
            if (Double.isNaN(clock)) clock = target;
            else clock = Math.min(Math.max(clock, s.stamp() - s.start() + 15d),
                    clock + Math.max(0, render-lastFrame) * Mth.clamp(1 + .045*(target-clock), .75, 1.25));
            lastFrame = render;
            return clock;
        }
    }

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException { BuilderInstances.register(event); }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            modelsBuffer = MultiBufferSource.immediate(new BufferBuilder(4096));
            provider = SceneRendering.register(GTLEnhancedcore.id("multiblock_builder"), INSTANCE);
        });
    }

    public static void accept(BuilderWire.Preview preview) {
        if (Minecraft.getInstance().level == null) return;
        if (preview.ghosts().isEmpty()) {
            if (preview.builder().equals(previewBuilder)) {
                previewBuilder = null;
                ghosts = List.of();
            }
        } else {
            previewBuilder = preview.builder();
            ghosts = preview.ghosts();
        }
    }

    @Override public void onResourcesReloaded(int generation) { BLOCKS.clear(); }
    @Override public void onLevelChanged() {
        // A new ClientLevel may already have received its packets before the scene provider receives this callback.
        BuilderWindow.active(); FIELDS.clear(); nearby.clear(); lightCells.clear(); BLOCKS.clear();
        ghosts = List.of(); previewBuilder = null;
    }

    @Override public void collect(SceneFrame frame) {
        var level = Minecraft.getInstance().level;
        if (level == null || MachineShaders.shadow()) return;
        long now = level.getGameTime();
        BuilderWindow.expire(now);
        var windows = BuilderWindow.active();
        if (FIELDS.size() > 0) FIELDS.keySet().retainAll(windows);
        BLOCKS.begin();
        if (windows.isEmpty() && ghosts.isEmpty()) return;
        var camera = camera(frame);
        frustum.set(frame.getProjection().mul(frame.getModelView(), viewProjection));
        if (now / 6 != lightEpoch) { lightCells.clear(); lightEpoch = now / 6; }
        nearby.clear(); nearby.addAll(windows);
        if (nearby.size() > 1) nearby.sort(Comparator.comparingDouble(w -> Math.min(w.show().pos().distToCenterSqr(camera),
                camera.distanceToSqr(w.show().arrayX(), w.show().arrayY(), w.show().arrayZ()))));
        int cap = BuilderWire.MAX_WINDOW;
        for (var w : nearby) {
            cap = Math.min(cap, w.show().capacity());
            if (BLOCKS.count >= cap) break;
            if (w.limit() <= w.first()) continue;
            FieldView v = FIELDS.get(w);
            if (v == null) { v = new FieldView(w.show()); FIELDS.put(w, v); }
            var s = w.show(); var pos = s.pos(); int n = s.count();
            double cx = pos.getX() + .5 - camera.x, cy = pos.getY() + .5 - camera.y, cz = pos.getZ() + .5 - camera.z;
            double t = v.time(w, frame, now); v.field.frame(t);
            int ring = w.slotCount(), limit = w.limit(), slot = w.first() % ring;
            for (int i = w.first(); i < limit && BLOCKS.count < cap; i++, slot = slot+1 == ring ? 0 : slot+1) {
                double appear = w.appearAtSlot(i, slot) - s.start();
                if (t < appear) continue;
                long at = w.departAtSlot(i, slot);
                double depart = at == Long.MAX_VALUE ? Double.POSITIVE_INFINITY : (double)(at-s.start());
                double land = depart + s.travel();
                // During the opening and hold, most (often all 100k) slots have no use for their target yet.
                int dx = 0, dy = 0, dz = 0;
                if (t >= depart) {
                    long target = w.targetAtSlot(slot);
                    int tx = BlockPos.getX(target), ty = BlockPos.getY(target), tz = BlockPos.getZ(target);
                    dx = tx-pos.getX(); dy = ty-pos.getY(); dz = tz-pos.getZ();
                    if (t >= land) {
                        lightPos.set(tx,ty,tz);
                        if (level.hasChunkAt(lightPos) && !level.getBlockState(lightPos).isAir()) continue;
                    }
                }
                int fieldSlot = n == ring ? slot : i % n;
                int j = fieldSlot * 4; seed.set(v.seeds[j], v.seeds[j+1], v.seeds[j+2], v.seeds[j+3]);
                v.field.sample(fieldSlot, seed, appear, depart, land, s.lift(), t, dx, dy, dz, model);
                if (model.w < .01f) continue;
                float x = (float)(cx+model.x), y = (float)(cy+model.y), z = (float)(cz+model.z);
                if (!frustum.testSphere(x, y, z, .90f)) continue;
                int light = light(level, pos.getX()+Mth.floor(model.x+.5f), pos.getY()+Mth.floor(model.y+.5f), pos.getZ()+Mth.floor(model.z+.5f));
                if (light < 0) continue;
                BLOCKS.add(w.stateAtSlot(slot), x*x+y*y+z*z > 80*80, x, y, z, model.w, light);
            }
        }
        if (BLOCKS.count > 0) {
            var box = PartBounds.box(camera.x+BLOCKS.minX-1, camera.y+BLOCKS.minY-1, camera.z+BLOCKS.minZ-1,
                    camera.x+BLOCKS.maxX+1, camera.y+BLOCKS.maxY+1, camera.z+BLOCKS.maxZ+1);
            frame.submit(ScenePart.builder(new PartKey(provider,0,0), SHOW, BLOCKS).blend(PartBlend.STRAIGHT).bounds(box).build());
        }
        if (!ghosts.isEmpty()) collectGhosts(frame, camera, level);
    }

    /** Light and chunk presence are spatially coherent. Never fetch a chunk to draw a flying block. */
    private int light(ClientLevel level, int x, int y, int z) {
        long cell = BlockPos.asLong(x >> 3, y >> 3, z >> 3);
        int cached = lightCells.get(cell);
        if (cached != 0) return cached - 2;
        lightPos.set((x & ~7) + 4, (y & ~7) + 4, (z & ~7) + 4);
        int value = -1;
        if (level.hasChunkAt(lightPos)) {
            int packed = LevelRenderer.getLightColor(level, lightPos);
            value = ((packed >>> 16) & 240) | ((packed >>> 4) & 15);
        }
        lightCells.put(cell,value+2);
        return value;
    }

    /** Number of unique block instances actually submitted to the GPU this frame, after frustum culling. */
    public static int drawnBlocks() { return BLOCKS.drawn; }

    private void collectGhosts(SceneFrame frame, Vec3 camera, ClientLevel level) {
        var shown = new ArrayList<BuilderWire.Ghost>();
        AABB bounds = null;
        for (var ghost : ghosts) {
            var pos = ghost.pos();
            if (ghost.state().getRenderShape() != RenderShape.MODEL
                    || !visible(pos.getX() + .5 - camera.x, pos.getY() + .5 - camera.y, pos.getZ() + .5 - camera.z, 52 * 52)
                    || !level.hasChunkAt(pos) || !level.getBlockState(pos).isAir()) continue;
            shown.add(ghost);
            var box = new AABB(pos);
            bounds = bounds == null ? box : bounds.minmax(box);
        }
        if (bounds != null) frame.submit(ScenePart.builder(PartKey.block(provider, previewBuilder, 1), PREVIEW, shown)
                    .blend(PartBlend.STRAIGHT).bounds(PartBounds.box(bounds)).build());
    }

    private boolean visible(double x, double y, double z, double rangeSq) {
        return x * x + y * y + z * z <= rangeSq && frustum.testAab(
                (float) (x - 1), (float) (y - 1), (float) (z - 1), (float) (x + 1), (float) (y + 1), (float) (z + 1));
    }

    private static void drawPreview(PartDrawContext context, List<ScenePart<List<BuilderWire.Ghost>>> parts) {
        var pose = context.getPoseStack();
        var camera = camera(context.getFrame());
        var minecraft = Minecraft.getInstance();
        var renderer = minecraft.getBlockRenderer();
        try (var ignored = new CelestialVfxState()) {
            context.bindTarget();
            VertexConsumer ghost = new GhostAlpha(modelsBuffer.getBuffer(RenderType.translucentMovingBlock()));
            for (var part : parts) for (var entry : part.getPayload()) {
                var pos = entry.pos();
                pose.pushPose();
                pose.translate(pos.getX() - camera.x + .035, pos.getY() - camera.y + .035, pos.getZ() - camera.z + .035);
                pose.scale(.93f, .93f, .93f);
                renderer.getModelRenderer().renderModel(pose.last(), ghost, entry.state(), renderer.getBlockModel(entry.state()),
                        1, 1, 1, LevelRenderer.getLightColor(minecraft.level, pos), OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
                pose.popPose();
            }
            modelsBuffer.endBatch();
        }
    }

    private static Vec3 camera(SceneFrame frame) { return new Vec3(frame.getCameraX(), frame.getCameraY(), frame.getCameraZ()); }

    private record GhostAlpha(VertexConsumer out) implements VertexConsumer {
        @Override public VertexConsumer vertex(double x, double y, double z) { out.vertex(x, y, z); return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { out.color(r, g, b, (int) (a * .34f)); return this; }
        @Override public VertexConsumer uv(float u, float v) { out.uv(u, v); return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { out.overlayCoords(u, v); return this; }
        @Override public VertexConsumer uv2(int u, int v) { out.uv2(u, v); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { out.normal(x, y, z); return this; }
        @Override public void endVertex() { out.endVertex(); }
        @Override public void defaultColor(int r, int g, int b, int a) { out.defaultColor(r, g, b, (int) (a * .34f)); }
        @Override public void unsetDefaultColor() { out.unsetDefaultColor(); }
    }
}

// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.common.structure.Dt3Frame;
import com.gtl.enhancedcore.common.structure.Dt3Views;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT},
    bus = Bus.MOD
)
public final class Dt3Renderer {
    private static final int METALS = 16;
    private static final Asset<Dt3Mesh> ASSET = new Asset<>(Dt3Mesh::new, m -> {}, 33, maps());
    private static ShaderInstance shader;
    private static final boolean AUDIT = Boolean.getBoolean("gtl.enhancedcore.dt3VisualAudit");
    private static volatile Dt3Renderer.DrawReceipt lastWorld;

    public static Dt3Renderer.DrawReceipt lastWorld() {
        return lastWorld;
    }

    private static Spec[] maps() {
        Spec[] maps = new Spec[33];

        for (int i = 0; i < maps.length; i++) {
            String name = i == 32 ? "grain" : Dt3Mesh.MATERIALS[i % 16].toLowerCase(Locale.ROOT) + (i < 16 ? "" : "_orm");
            maps[i] = new Spec(
                GTLEnhancedcore.id("textures/formed/dimensionally_transcendent_plasma_forge/" + name + ".png"), 0, 0, i < 16 ? '豃' : '聘', 8, false
            );
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        shader = null;

        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id("plasma_forge_dt3"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), s -> {
                shader = s;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("DT-3 shader unavailable, keeping the authored block hull", var2);
        }
    }

    public static Asset<?> previewAsset() {
        return ASSET;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Dt3Views leases, float light) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (shader != null && level != null) {
            long now = level.getGameTime();
            float partial = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vec3 eye = e.getCamera().getPosition();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Dt3Frame f : leases.values()) {
                    if (now - f.tick <= 60L && MachineView.visible(e, f.bounds)) {
                        Dt3Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            BlockPos origin = f.placement.origin();
                            Matrix4f mat = new Matrix4f();
                            GiantMachinePass.worldFrame(mat, view, eye, origin, f.placement.basis());
                            pass.begin(shader, e.getProjectionMatrix(), light);
                            boolean loaded = level.hasChunkAt(origin);
                            float day = level.dimensionType().hasSkyLight() ? level.getSkyDarken(partial) : 0.0F;
                            float sky = day * (loaded ? level.getBrightness(LightLayer.SKY, origin.above(130)) / 15.0F : 1.0F);
                            float block = loaded ? level.getBrightness(LightLayer.BLOCK, origin) / 15.0F : 0.0F;
                            boolean effects = GalaxyEffectSettings.quality() > 0 && f.effects;
                            draw(mesh, f, now, partial, mat, sun, sky, block, effects);
                            if (AUDIT) {
                                Dt3Frame.Pose c = f.pose(2, now, partial);
                                BlockPos controller = origin.offset(f.placement.y().multiply(3)).offset(f.placement.z().multiply(-52));
                                lastWorld = new Dt3Renderer.DrawReceipt(
                                    level.dimension().location(),
                                    controller,
                                    now,
                                    f.mask,
                                    effects,
                                    MachineShaders.shaderPack(),
                                    f.pose(0, now, partial).frame(),
                                    f.pose(1, now, partial).frame(),
                                    c.frame(),
                                    Dt3Frame.travel(5, 1, c)
                                );
                            }
                        }
                    }
                }
            }
        }
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (shader != null) {
            Dt3Mesh mesh = ASSET.model();
            if (mesh != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(shader, projection, 1.0F);
                    draw(mesh, null, 0L, 0.0F, frame, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, GalaxyEffectSettings.quality() > 0);
                }
            }
        }
    }

    private static void draw(Dt3Mesh mesh, Dt3Frame f, long now, float partial, Matrix4f mat, Vector3f sun, float sky, float block, boolean fx) {
        ShaderInstance s = shader;
        s.safeGetUniform("ModelViewMat").set(mat);
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, fx ? 1.0F : 0.0F);
        s.setSampler("GrainMap", ASSET.texture(32));
        Dt3Frame.Pose[] p = new Dt3Frame.Pose[3];

        for (int lane = 0; lane < 3; lane++) {
            p[lane] = f == null ? new Dt3Frame.Pose(16.0F, 0.0F) : f.pose(lane, now, partial);
        }

        float[][] weights = new float[mesh.keys.size()][];

        for (int i = 0; i < weights.length; i++) {
            float[][] poses = mesh.keys.get(i);
            Dt3Frame.Pose w = p[mesh.tracks.get(i).charAt(0) - 'A'];
            int at = (int)w.frame();
            float d = w.frame() - at;
            float[] blend = new float[poses[0].length];
            weights[i] = blend;

            for (int q = 0; q < blend.length; q++) {
                blend[q] = w.interpolate(poses[16][q], poses[at][q] + d * (poses[at + 1][q] - poses[at][q]));
            }
        }

        for (int layer = 0; layer < 2; layer++) {
            boolean add = layer == 1;

            try {
                for (Dt3Mesh.Range r : mesh.ranges) {
                    int m = r.material();
                    int g = r.group();
                    boolean morph = g >= 6;
                    String group = morph ? mesh.tracks.get(g - 6) : "";
                    if (!morph || fx && (group.charAt(0) != 'C' || f == null || f.heat != 0)) {
                        boolean surface = morph && (group.endsWith(".Plasma") || group.equals("C.Billet") || group.equals("C.Pour"));
                        if ((morph && !surface) == add) {
                            int mode = m < 16 ? 0 : (!morph ? 1 : (surface ? 2 : 3));
                            s.safeGetUniform("Mode").set(mode);
                            s.safeGetUniform("Morph").set(morph ? 1 : 0);
                            if (morph) {
                                float[] v = weights[g - 6];
                                int k = r.channelBase();
                                int len = group.equals("C.Sparks") ? 3 : v.length;
                                s.safeGetUniform("Weights").set(v[k], len > 1 ? v[k + 1] : 0.0F, len > 2 ? v[k + 2] : 0.0F, len > 3 ? v[k + 3] : 0.0F);
                                s.safeGetUniform("Pulse").set(len > 4 ? v[k + 4] : 0.0F);
                            }

                            Dt3Frame.Pose w = g > 0 && g < 6 ? p[Dt3Frame.bank(g)] : p[0];
                            s.safeGetUniform("Travel").set(morph ? 0.0F : Dt3Frame.travel(g, 0, w), morph ? 0.0F : Dt3Frame.travel(g, 1, w));
                            float[] color = mesh.color[m];
                            s.safeGetUniform("Emission").set(color[0], color[1], color[2], color[3]);
                            s.setSampler("BaseMap", ASSET.texture(m < 16 ? m : 0));
                            s.setSampler("OrmMap", ASSET.texture(m < 16 ? 16 + m : 16));
                            s.apply();
                            if (add) {
                                RenderSystem.enableBlend();
                                RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                                RenderSystem.depthMask(false);
                            } else {
                                RenderSystem.disableBlend();
                                RenderSystem.depthMask(true);
                            }

                            r.mesh().riftRange(r.first(), r.count());
                        }
                    }
                }
            } finally {
                if (add) {
                    RenderSystem.disableBlend();
                    RenderSystem.depthMask(true);
                }
            }
        }
    }

    public record DrawReceipt(
        ResourceLocation dimension, BlockPos controller, long tick, int mask, boolean effects, boolean shaderPack, float a, float b, float c, float hammerY
    ) {
    }
}

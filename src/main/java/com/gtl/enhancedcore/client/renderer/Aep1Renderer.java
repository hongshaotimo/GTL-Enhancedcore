// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.Aep1Clock;
import com.gtl.enhancedcore.common.structure.Aep1Collider;
import com.gtl.enhancedcore.common.structure.Aep1Pose;
import com.gtl.enhancedcore.common.structure.Aep1Site;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.List;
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
public final class Aep1Renderer {
    private static final int N = 13;
    private static final Asset<Aep1Mesh> ASSET = new Asset<>(Aep1Mesh::new, m -> {}, 26, maps());
    private static final boolean AUDIT = Boolean.getBoolean("gtl.enhancedcore.aep1VisualAudit");
    private static volatile Aep1Renderer.DrawReceipt lastDraw;
    private static ShaderInstance s;

    public static Aep1Renderer.DrawReceipt lastDraw() {
        return lastDraw;
    }

    private static Spec[] maps() {
        Spec[] maps = new Spec[26];

        for (int i = 0; i < maps.length; i++) {
            String mat = Aep1Mesh.MATERIALS[i % 13].toLowerCase(Locale.ROOT) + (i >= 13 ? "_orm" : "");
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/atomic_energy_excitation_plant/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i < 13 ? '豃' : '聘', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("atomic_energy_aep1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("AEP-1 renderer not available, leaving original AEP-1 blocks", var2);
        }
    }

    public static Motion clientMotion(BlockPos controller) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return Motion.STILL;
        } else {
            for (Aep1Site site : DraconicVolumes.of(level).aep1s()) {
                if (site.formed() && site.machine.getPos().equals(controller)) {
                    return site.motion();
                }
            }

            for (Visual image : ShellClient.images(Kind.FORGE)) {
                if (image.motion.phase() == 729L && image.shape.controller().equals(controller)) {
                    return image.motion;
                }
            }

            return Motion.STILL;
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 729L) {
                return true;
            }
        }

        return false;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Aep1Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Aep1Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Aep1Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        Aep1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            Matrix4f frame = new Matrix4f();
                            GiantMachinePass.worldFrame(frame, view, eye, site.site.origin(), site.site.basis());
                            ShellClient.claim(site.machine.getPos());
                            BlockPos origin = BlockPos.of(site.site.pos(0, 43, 0));
                            if (level.getChunkSource().getChunkNow(origin.getX() >> 4, origin.getZ() >> 4) == null) {
                                origin = BlockPos.containing(eye);
                            }

                            worldDraw(
                                site.machine.getPos(),
                                now,
                                pt,
                                false,
                                mesh,
                                frame,
                                site.frame(now, pt),
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, origin) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, origin) / 15.0F,
                                quality > 0 && !site.motion().has(2)
                            );
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion m = image.motion;
                    if (m.phase() == 729L && Aep1Clock.valid(m.count()) && image.visible(e)) {
                        Aep1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin().above(43);
                            if (level.getChunkSource().getChunkNow(lightPos.getX() >> 4, lightPos.getZ() >> 4) == null) {
                                lightPos = BlockPos.containing(eye);
                            }

                            Aep1Clock.Frame w = Aep1Clock.at(m, now, pt);
                            worldDraw(
                                image.shape.controller(),
                                now,
                                pt,
                                true,
                                mesh,
                                image.frame(view, eye),
                                w,
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, lightPos) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, lightPos) / 15.0F,
                                image.quality() > 0 && !m.has(2)
                            );
                        }
                    }
                }
            }
        }
    }

    public static Asset<?> previewAsset() {
        return ASSET;
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (s != null) {
            Aep1Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, Aep1Clock.STILL, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false);
                }
            }
        }
    }

    private static void worldDraw(
        BlockPos controller,
        long now,
        float pt,
        boolean detached,
        Aep1Mesh mesh,
        Matrix4f frame,
        Aep1Clock.Frame w,
        Vector3f sun,
        float sky,
        float block,
        boolean fx
    ) {
        draw(mesh, frame, w, sun, sky, block, fx);
        if (AUDIT) {
            boolean field = fx && w.visible() > 1.0E-4F;
            lastDraw = new Aep1Renderer.DrawReceipt(
                controller.immutable(),
                now,
                pt,
                w.phase(),
                MachineShaders.shaderPack(),
                GiantMachinePass.writingMaterials(),
                detached,
                mesh.solids.size(),
                2 * mesh.quartz.size(),
                field ? 2 * mesh.mist.size() : 0,
                field ? mesh.field.size() : 0
            );
        }
    }

    private static void draw(Aep1Mesh mesh, Matrix4f frame, Aep1Clock.Frame w, Vector3f sun, float sky, float block, boolean fx) {
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.safeGetUniform("Morph").set(0);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        int group = -1;

        for (Aep1Mesh.Range range : mesh.solids) {
            if (range.group() != group) {
                group = range.group();
                s.safeGetUniform("ModelViewMat").set(group == 0 ? frame : Aep1Pose.append(new Matrix4f(frame), group, w));
            }

            int mat = range.material();
            emission(mesh, mat, mat < 13 ? 0 : 1);
            s.apply();
            range.mesh().riftRange(range.first(), range.count());
        }

        s.safeGetUniform("ModelViewMat").set(frame);
        sort(mesh.quartz, mesh.quartzOrder, mesh.quartzDepth, frame, null);
        float strength = fx ? w.visible() : 0.0F;
        boolean running = strength > 1.0E-4F;
        float[] mistWeights = null;
        if (running) {
            float ff = w.fieldFrame();
            int f = (int)ff;
            float f0 = ff - f;

            for (int g = 0; g < mesh.keys.length; g++) {
                float[] v = mesh.weights[g];
                float[] a = mesh.keys[g][f];
                float[] b = mesh.keys[g][f + 1];

                for (int i = 0; i < v.length; i++) {
                    v[i] = (a[i] + (b[i] - a[i]) * f0) * strength;
                }
            }

            mistWeights = mesh.weights[Aep1Mesh.TRACKS.indexOf("Mantle")];
            sort(mesh.mist, mesh.mistOrder, mesh.mistDepth, frame, mistWeights);
        }

        try {
            film(mesh, 20, mesh.quartz, mesh.quartzOrder, null, 1.0F, -1);
            if (running) {
                film(mesh, 21, mesh.mist, mesh.mistOrder, mistWeights, strength, -1);
                s.safeGetUniform("Morph").set(1);
                int var22 = -1;

                for (Aep1Mesh.Range range : mesh.field) {
                    if (range.group() != var22) {
                        var22 = range.group();
                        weights(mesh.weights[var22], strength);
                    }

                    emission(mesh, range.material(), 2);
                    s.apply();
                    RenderSystem.enableBlend();
                    RenderSystem.depthMask(false);
                    RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                    range.mesh().aepRange(range.first(), range.count());
                }

                film(mesh, 21, mesh.mist, mesh.mistOrder, mistWeights, strength, 1);
            }

            film(mesh, 20, mesh.quartz, mesh.quartzOrder, null, 1.0F, 1);
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
        }
    }

    private static void sort(List<Aep1Mesh.Film> spans, int[] order, float[] depths, Matrix4f frame, float[] w) {
        int i = 0;

        while (i < spans.size()) {
            float[][] c = spans.get(i).center();
            float x = c[0][0];
            float y = c[0][1];
            float z = c[0][2];
            if (w != null) {
                for (int k = 1; k < c.length; k++) {
                    float p = w[k - 1];
                    x += c[k][0] * p;
                    y += c[k][1] * p;
                    z += c[k][2] * p;
                }
            }

            float d = frame.m02() * x + frame.m12() * y + frame.m22() * z;
            depths[i] = d;

            int j;
            for (j = i; j > 0 && depths[order[j - 1]] > d; j--) {
                order[j] = order[j - 1];
            }

            order[j] = i++;
        }
    }

    private static void film(Aep1Mesh mesh, int mat, List<Aep1Mesh.Film> spans, int[] order, float[] w, float strength, int side) {
        s.safeGetUniform("ThinSide").set(side);
        s.safeGetUniform("Morph").set(w == null ? 0 : 1);
        if (w != null) {
            weights(w, strength);
        } else {
            s.safeGetUniform("Strength").set(strength);
        }

        s.safeGetUniform("Film").set(mesh.filmAlpha[mat], mesh.filmRough[mat]);
        emission(mesh, mat, 3);
        s.apply();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.blendFuncSeparate(1, 771, 1, 771);

        for (int i : order) {
            Aep1Mesh.Film pane = spans.get(i);
            if (w == null) {
                pane.mesh().riftRange(pane.first(), pane.count());
            } else {
                pane.mesh().aepRange(pane.first(), pane.count());
            }
        }
    }

    private static void weights(float[] w, float strength) {
        s.safeGetUniform("Weights0").set(w[0], w[1], w[2], w[3]);
        s.safeGetUniform("Weights1").set(w[4], w[5], w[6]);
        s.safeGetUniform("Strength").set(strength);
    }

    private static void emission(Aep1Mesh mesh, int m, int mode) {
        float[] c = mesh.colors[m];
        s.safeGetUniform("Mode").set(mode);
        s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
        s.setSampler("BaseMap", ASSET.texture(m < 13 ? m : 0));
        s.setSampler("OrmMap", ASSET.texture(m < 13 ? m + 13 : 13));
    }

    public record DrawReceipt(
        BlockPos controller,
        long tick,
        float partial,
        double phase,
        boolean shaderPack,
        boolean materialPass,
        boolean detached,
        int opaque,
        int quartz,
        int mist,
        int additive
    ) {
    }
}

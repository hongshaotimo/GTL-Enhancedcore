// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.NeutronAna2Clock;
import com.gtl.enhancedcore.common.structure.NeutronAna2Collider;
import com.gtl.enhancedcore.common.structure.NeutronAna2Pose;
import com.gtl.enhancedcore.common.structure.NeutronAna2Site;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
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
public final class NeutronAna2Renderer {
    private static final int N = 14;
    private static final Asset<NeutronAna2Mesh> ASSET = new Asset<>(NeutronAna2Mesh::new, m -> {}, 28, maps());
    private static ShaderInstance s;

    private static Spec[] maps() {
        Spec[] maps = new Spec[28];

        for (int i = 0; i < maps.length; i++) {
            String mat = NeutronAna2Mesh.MATERIALS[i % 14].toLowerCase(Locale.ROOT) + (i >= 14 ? "_orm" : "");
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/advanced_neutron_activator/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i < 14 ? '豃' : '聘', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("advanced_neutron_ana2"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("ANA-2 renderer not available, leaving original ANA-2 blocks", var2);
        }
    }

    public static Motion clientMotion(BlockPos controller) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return Motion.STILL;
        } else {
            for (NeutronAna2Site site : DraconicVolumes.of(level).neutronAna2s()) {
                if (site.formed() && site.machine.getPos().equals(controller)) {
                    return site.motion();
                }
            }

            for (Visual image : ShellClient.images(Kind.FORGE)) {
                if (image.motion.phase() == 728L && image.shape.controller().equals(controller)) {
                    return image.motion;
                }
            }

            return Motion.STILL;
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 728L) {
                return true;
            }
        }

        return false;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, NeutronAna2Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && NeutronAna2Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (NeutronAna2Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        NeutronAna2Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            Matrix4f frame = new Matrix4f();
                            GiantMachinePass.worldFrame(frame, view, eye, site.site.origin(), site.site.basis());
                            ShellClient.claim(site.machine.getPos());
                            BlockPos origin = BlockPos.of(site.site.pos(0, 96, 0));
                            if (level.getChunkSource().getChunkNow(origin.getX() >> 4, origin.getZ() >> 4) == null) {
                                origin = BlockPos.containing(eye);
                            }

                            draw(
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
                    if (m.phase() == 728L && NeutronAna2Clock.valid(m.count()) && image.visible(e)) {
                        NeutronAna2Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin().above(96);
                            if (level.getChunkSource().getChunkNow(lightPos.getX() >> 4, lightPos.getZ() >> 4) == null) {
                                lightPos = BlockPos.containing(eye);
                            }

                            NeutronAna2Clock.Frame w = NeutronAna2Clock.at(m, now, pt);
                            draw(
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
            NeutronAna2Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, NeutronAna2Clock.STILL, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false);
                }
            }
        }
    }

    private static void draw(NeutronAna2Mesh mesh, Matrix4f frame, NeutronAna2Clock.Frame w, Vector3f sun, float sky, float block, boolean fx) {
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.safeGetUniform("Morph").set(0);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        int group = -1;

        for (NeutronAna2Mesh.Range range : mesh.solids) {
            if (range.group() != group) {
                group = range.group();
                s.safeGetUniform("ModelViewMat").set(group == 0 ? frame : NeutronAna2Pose.append(new Matrix4f(frame), group, w));
            }

            int mat = range.material();
            emission(mesh, mat, mat < 14 ? 0 : 1);
            s.apply();
            range.mesh().riftRange(range.first(), range.count());
        }

        if (fx && !(w.load() < 1.0E-4F)) {
            s.safeGetUniform("ModelViewMat").set(frame);
            s.safeGetUniform("Morph").set(1);
            float ff = w.fieldFrame();
            float load = w.load();
            float visible = w.visible();
            float stroke = NeutronAna2Pose.stroke(w);
            int f = (int)ff;
            float sub = ff - f;

            for (int g = 0; g < mesh.keys.length; g++) {
                float[] v = mesh.weights[g];
                float[] left = mesh.keys[g][f];
                float[] right = mesh.keys[g][f + 1];
                float gain = g >= 4 ? load : visible;

                for (int i = 0; i < NeutronAna2Mesh.channels(g); i++) {
                    v[i] = (left[i] + (right[i] - left[i]) * sub) * gain;
                }

                if (g < 4) {
                    v[0] = stroke;
                    v[1] = visible;
                }
            }

            try {
                if (visible > 1.0E-4F) {
                    float[] v = mesh.weights[1];
                    int i = 0;

                    while (i < mesh.film.size()) {
                        float[][] c = mesh.film.get(i).center();
                        float x = c[0][0];
                        float y = c[0][1];
                        float z = c[0][2];

                        for (int k = 1; k < c.length; k++) {
                            float a = v[k - 1];
                            x += a * c[k][0];
                            y += a * c[k][1];
                            z += a * c[k][2];
                        }

                        float d = frame.m02() * x + frame.m12() * y + frame.m22() * z;
                        mesh.filmDepth[i] = d;

                        int j;
                        for (j = i; j > 0 && mesh.filmDepth[mesh.filmOrder[j - 1]] > d; j--) {
                            mesh.filmOrder[j] = mesh.filmOrder[j - 1];
                        }

                        mesh.filmOrder[j] = i++;
                    }

                    weights(v, visible);
                    s.safeGetUniform("Film").set(mesh.filmAlpha, mesh.filmRough);
                    emission(mesh, 21, 3);
                    s.apply();
                    RenderSystem.enableBlend();
                    RenderSystem.depthMask(false);
                    RenderSystem.blendFuncSeparate(1, 771, 1, 771);

                    for (int j : mesh.filmOrder) {
                        NeutronAna2Mesh.Film span = mesh.film.get(j);
                        span.mesh().neutronRange(span.first(), span.count());
                    }
                }

                int var25 = -1;

                for (NeutronAna2Mesh.Range range : mesh.field) {
                    int g = range.group();
                    float strength = g >= 4 ? load : visible;
                    if (!(strength < 1.0E-4F)) {
                        if (g != var25) {
                            var25 = g;
                            weights(mesh.weights[g], strength);
                        }

                        emission(mesh, range.material(), 2);
                        s.apply();
                        RenderSystem.enableBlend();
                        RenderSystem.depthMask(false);
                        RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                        range.mesh().neutronRange(range.first(), range.count());
                    }
                }
            } finally {
                RenderSystem.disableBlend();
                RenderSystem.depthMask(true);
            }
        }
    }

    private static void weights(float[] w, float strength) {
        s.safeGetUniform("Weights0").set(w[0], w[1], w[2], w[3]);
        s.safeGetUniform("Weights1").set(w[4], w[5], w[6], w[7]);
        s.safeGetUniform("Weights2").set(w[8], w[9], w[10], w[11]);
        s.safeGetUniform("Weights3").set(w[12], w[13]);
        s.safeGetUniform("Strength").set(strength);
    }

    private static void emission(NeutronAna2Mesh mesh, int m, int mode) {
        float[] c = mesh.colors[m];
        s.safeGetUniform("Mode").set(mode);
        s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
        s.setSampler("BaseMap", ASSET.texture(m < 14 ? m : 0));
        s.setSampler("OrmMap", ASSET.texture(m < 14 ? m + 14 : 14));
    }
}

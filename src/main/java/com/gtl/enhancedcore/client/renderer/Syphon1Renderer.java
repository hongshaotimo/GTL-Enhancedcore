// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Syphon1Clock;
import com.gtl.enhancedcore.common.structure.Syphon1Collider;
import com.gtl.enhancedcore.common.structure.Syphon1Pose;
import com.gtl.enhancedcore.common.structure.Syphon1Site;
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
public final class Syphon1Renderer {
    private static final int N = 12;
    private static final int GRAIN = 24;
    private static final Asset<Syphon1Mesh> ASSET = new Asset<>(Syphon1Mesh::new, m -> {}, 25, maps());
    private static ShaderInstance s;

    private static Spec[] maps() {
        Spec[] maps = new Spec[25];

        for (int i = 0; i < maps.length; i++) {
            String mat = i == 24 ? "grain" : Syphon1Mesh.MATERIALS[i % 12].toLowerCase(Locale.ROOT) + (i >= 12 ? "_orm" : "");
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/quantum_syphon_matrix/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i < 12 ? '豃' : '聘', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("quantum_syphon_qs1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("QS-1 renderer not available, leaving original QS-1 blocks", var2);
        }
    }

    public static int clientPalette(BlockPos controller) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return 0;
        } else {
            for (Syphon1Site site : DraconicVolumes.of(level).syphon1s()) {
                if (site.formed() && site.machine.getPos().equals(controller)) {
                    return site.visualFluid();
                }
            }

            for (Visual image : ShellClient.images(Kind.FORGE)) {
                if (image.motion.phase() == 725L && image.shape.controller().equals(controller)) {
                    return Syphon1Site.palette(image.motion);
                }
            }

            return 0;
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 725L) {
                return true;
            }
        }

        return false;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Syphon1Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Syphon1Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Syphon1Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        Syphon1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            Matrix4f frame = new Matrix4f();
                            GiantMachinePass.worldFrame(frame, view, eye, site.site.origin(), site.site.basis());
                            ShellClient.claim(site.machine.getPos());
                            BlockPos origin = site.site.origin();
                            draw(
                                mesh,
                                frame,
                                site.frame(now, pt),
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, origin) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, origin) / 15.0F,
                                quality > 0 && !site.motion().has(2),
                                site.visualFluid()
                            );
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion m = image.motion;
                    if (m.phase() == 725L && Syphon1Clock.valid(m.count()) && image.visible(e)) {
                        Syphon1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin();
                            if (level.getChunkSource().getChunkNow(lightPos.getX() >> 4, lightPos.getZ() >> 4) == null) {
                                lightPos = BlockPos.containing(eye);
                            }

                            Syphon1Clock.Frame w = Syphon1Clock.at(m, now, pt);
                            draw(
                                mesh,
                                image.frame(view, eye),
                                w,
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, lightPos) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, lightPos) / 15.0F,
                                image.quality() > 0 && !m.has(2),
                                Syphon1Site.palette(m)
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
            Syphon1Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, Syphon1Clock.STILL, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false, 0);
                }
            }
        }
    }

    private static void draw(Syphon1Mesh mesh, Matrix4f frame, Syphon1Clock.Frame w, Vector3f sun, float sky, float block, boolean fx, int palette) {
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.setSampler("GrainMap", ASSET.texture(24));
        s.safeGetUniform("Morph").set(0);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        int group = -1;

        for (Syphon1Mesh.Range range : mesh.ranges) {
            if (range.group() >= 10) {
                break;
            }

            if (range.group() != group) {
                group = range.group();
                s.safeGetUniform("ModelViewMat").set(group == 0 ? frame : Syphon1Pose.append(new Matrix4f(frame), group, w.phase()));
            }

            emission(mesh, range.material(), range.material() < 12 ? 0 : 1, 0);
            s.apply();
            range.mesh().riftRange(range.first(), range.count());
        }

        if (fx && palette >= 1 && palette <= 4 && !(w.amount() < 1.0E-4F)) {
            s.safeGetUniform("ModelViewMat").set(frame);
            s.safeGetUniform("Morph").set(1);
            float ff = w.fieldFrame();
            float amount = w.amount();
            int f = (int)ff;
            float sub = ff - f;

            for (int track = 0; track < mesh.tracks.size(); track++) {
                float[][] keys = mesh.keys.get(track);
                float[] l = keys[f];
                float[] r = keys[f + 1];
                float[] v = mesh.weights[track];

                for (int i = 0; i < 11; i++) {
                    v[i] = lerp(l[i], r[i], sub);
                }

                v[0] *= amount;
                if (!mesh.tracks.get(track).startsWith("Flux")) {
                    v[1] = 0.5F + (v[1] - 0.5F) * amount;
                    v[2] = 0.5F + (v[2] - 0.5F) * amount;
                }
            }

            int n = 0;

            for (int i = 0; i < mesh.centers.size(); i++) {
                Syphon1Mesh.Range range = mesh.ranges.get(mesh.optical + i);
                float[] weight = mesh.weights[range.group() - 10];
                if (!(weight[0] < 1.0E-4F)) {
                    float[][] c = mesh.centers.get(i);
                    float x = c[0][0];
                    float y = c[0][1];
                    float z = c[0][2];

                    for (int k = 1; k < c.length; k++) {
                        x += c[k][0] * weight[k - 1];
                        y += c[k][1] * weight[k - 1];
                        z += c[k][2] * weight[k - 1];
                    }

                    float depth = frame.m02() * x + frame.m12() * y + frame.m22() * z;
                    mesh.eyeDepth[i] = depth;

                    int j;
                    for (j = n++; j > 0 && mesh.eyeDepth[mesh.order[j - 1]] > depth; j--) {
                        mesh.order[j] = mesh.order[j - 1];
                    }

                    mesh.order[j] = i;
                }
            }

            try {
                for (int j = 0; j < n; j++) {
                    Syphon1Mesh.Range range = mesh.ranges.get(mesh.optical + mesh.order[j]);
                    float[] v = mesh.weights[range.group() - 10];
                    s.safeGetUniform("Weights").set(v[0], v[1], v[2], v[3]);
                    s.safeGetUniform("PathA").set(v[4], v[5], v[6], v[7]);
                    s.safeGetUniform("PathB").set(v[8], v[9], v[10]);
                    int mat = range.material();
                    boolean film = mesh.alpha[mat] > 0.0F;
                    emission(mesh, mat, film ? 3 : 2, palette);
                    s.apply();
                    RenderSystem.enableBlend();
                    if (film) {
                        RenderSystem.blendFuncSeparate(1, 771, 1, 771);
                    } else {
                        RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                    }

                    RenderSystem.depthMask(false);
                    range.mesh().syphonRange(range.first(), range.count());
                }
            } finally {
                RenderSystem.disableBlend();
                RenderSystem.depthMask(true);
            }
        }
    }

    private static float lerp(float a, float b, float x) {
        return a + (b - a) * x;
    }

    private static void emission(Syphon1Mesh mesh, int mat, int mode, int palette) {
        float[] c = mode >= 2 ? mesh.tint[palette][mat] : mesh.color[mat];
        if (mode == 3) {
            s.safeGetUniform("Film").set(mesh.alpha[mat], mesh.roughness[mat]);
        }

        s.safeGetUniform("Mode").set(mode);
        s.safeGetUniform("Emission").set(c[0], c[1], c[2], mesh.color[mat][3]);
        s.setSampler("BaseMap", ASSET.texture(mat < 12 ? mat : 0));
        s.setSampler("OrmMap", ASSET.texture(mat < 12 ? mat + 12 : 12));
    }
}

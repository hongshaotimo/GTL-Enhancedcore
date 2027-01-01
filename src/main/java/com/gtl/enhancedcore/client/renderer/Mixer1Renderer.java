// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.Mixer1Clock;
import com.gtl.enhancedcore.common.structure.Mixer1Collider;
import com.gtl.enhancedcore.common.structure.Mixer1Pose;
import com.gtl.enhancedcore.common.structure.Mixer1Site;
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
public final class Mixer1Renderer {
    private static final int N = 18;
    private static final int GRAIN = 36;
    private static final Asset<Mixer1Mesh> ASSET = new Asset<>(Mixer1Mesh::new, m -> {}, 37, maps());
    private static ShaderInstance s;

    private static Spec[] maps() {
        Spec[] maps = new Spec[37];

        for (int i = 0; i < maps.length; i++) {
            String mat = i == 36 ? "grain" : Mixer1Mesh.MATERIALS[i % 18].toLowerCase(Locale.ROOT) + (i >= 18 ? "_orm" : "");
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/dimensionally_transcendent_mixer/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i < 18 ? '豃' : '聘', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("transcendent_mixer_dm1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("DM-1 renderer not available, leaving original DM-1 blocks", var2);
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 722L) {
                return true;
            }
        }

        return false;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Mixer1Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Mixer1Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Mixer1Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        Mixer1Mesh mesh = ASSET.model();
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
                                quality > 0 && !site.motion().has(2)
                            );
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion m = image.motion;
                    if (m.phase() == 722L && Mixer1Clock.valid(m.count()) && image.visible(e)) {
                        Mixer1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin();
                            if (level.getChunkSource().getChunkNow(lightPos.getX() >> 4, lightPos.getZ() >> 4) == null) {
                                lightPos = BlockPos.containing(eye);
                            }

                            Mixer1Clock.Frame w = Mixer1Clock.at(m, now, pt);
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
            Mixer1Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, Mixer1Clock.STILL, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false);
                }
            }
        }
    }

    private static void draw(Mixer1Mesh mesh, Matrix4f frame, Mixer1Clock.Frame w, Vector3f sun, float sky, float block, boolean fx) {
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.setSampler("GrainMap", ASSET.texture(36));
        s.safeGetUniform("Morph").set(0);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        int group = -1;

        for (Mixer1Mesh.Range range : mesh.ranges) {
            if (range.group() >= 4) {
                break;
            }

            if (range.group() != group) {
                group = range.group();
                s.safeGetUniform("ModelViewMat").set(group == 0 ? frame : Mixer1Pose.append(new Matrix4f(frame), group, w.phase()));
            }

            emission(mesh, range.material(), range.material() < 18 ? 0 : 1);
            s.apply();
            range.mesh().riftRange(range.first(), range.count());
        }

        if (fx && !(w.amount() < 1.0E-4F)) {
            s.safeGetUniform("ModelViewMat").set(frame);
            s.safeGetUniform("Morph").set(1);
            float ff = w.fieldFrame();
            float amount = w.amount();
            int f = (int)ff;
            float sub = ff - f;
            int var29 = -1;
            float p = 0.0F;

            try {
                for (Mixer1Mesh.Range range : mesh.ranges) {
                    if (range.group() >= 4) {
                        if (range.group() != var29) {
                            var29 = range.group();
                            int track = var29 - 4;
                            float[][] row = mesh.keys.get(track);
                            float[] l = row[f];
                            float[] r = row[f + 1];
                            p = lerp(l[0], r[0], sub) * amount;
                            if (p < 1.0E-4F) {
                                continue;
                            }

                            String name = mesh.tracks.get(track);
                            boolean drift = name.contains("Drift");
                            boolean swirl = name.startsWith("Swirl");
                            float a = lerp(l[1], r[1], sub);
                            float b = lerp(l[2], r[2], sub);
                            float c = lerp(l[3], r[3], sub);
                            float d = lerp(l[4], r[4], sub);
                            if (drift) {
                                c = 0.5F + (c - 0.5F) * amount;
                                d = 0.5F + (d - 0.5F) * amount;
                            } else if (swirl) {
                                a = 0.5F + (a - 0.5F) * amount;
                                b = 0.5F + (b - 0.5F) * amount;
                            } else {
                                b = 0.5F + (b - 0.5F) * amount;
                                c = 0.5F + (c - 0.5F) * amount;
                            }

                            s.safeGetUniform("Weights").set(p, a, b, c);
                            s.safeGetUniform("Pulse").set(d);
                        }

                        if (!(p < 1.0E-4F)) {
                            emission(mesh, range.material(), 2);
                            s.apply();
                            RenderSystem.enableBlend();
                            RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                            RenderSystem.depthMask(false);
                            range.mesh().riftRange(range.first(), range.count());
                        }
                    }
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

    private static void emission(Mixer1Mesh mesh, int mat, int mode) {
        float[] c = mesh.color[mat];
        s.safeGetUniform("Mode").set(mode);
        s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
        s.setSampler("BaseMap", ASSET.texture(mat < 18 ? mat : 0));
        s.setSampler("OrmMap", ASSET.texture(mat < 18 ? mat + 18 : 18));
    }
}

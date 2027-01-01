// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.Culture1Clock;
import com.gtl.enhancedcore.common.structure.Culture1Collider;
import com.gtl.enhancedcore.common.structure.Culture1Pose;
import com.gtl.enhancedcore.common.structure.Culture1Site;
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
public final class Culture1Renderer {
    private static final int N = 12;
    private static final int GRAIN = 24;
    private static final Asset<Culture1Mesh> ASSET = new Asset<>(Culture1Mesh::new, Culture1Renderer::install, 25, maps());
    private static ShaderInstance s;
    private static Culture1Mesh streamOwner;

    private static void install(Culture1Mesh next) {
        Culture1Mesh retiring = streamOwner;
        streamOwner = next;
        if (retiring != null && retiring != next) {
            retiring.close();
        }
    }

    private static Spec[] maps() {
        Spec[] maps = new Spec[25];

        for (int i = 0; i < maps.length; i++) {
            String mat = i == 24 ? "grain" : Culture1Mesh.MAT[i % 12].toLowerCase(Locale.ROOT) + (i >= 12 ? "_orm" : "");
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/huge_incubator/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i < 12 ? '豃' : '聘', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("huge_incubator_hi1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("HI-1 renderer not available, leaving original HI-1 blocks", var2);
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 724L) {
                return true;
            }
        }

        return false;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Culture1Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Culture1Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Culture1Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        Culture1Mesh mesh = ASSET.model();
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
                                quality > 0,
                                quality > 0 && !site.motion().has(2)
                            );
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion m = image.motion;
                    if (m.phase() == 724L && Culture1Clock.valid(m.count()) && image.visible(e)) {
                        Culture1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin();
                            if (level.getChunkSource().getChunkNow(lightPos.getX() >> 4, lightPos.getZ() >> 4) == null) {
                                lightPos = BlockPos.containing(eye);
                            }

                            Culture1Clock.Frame w = Culture1Clock.at(m, now, pt);
                            draw(
                                mesh,
                                image.frame(view, eye),
                                w,
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, lightPos) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, lightPos) / 15.0F,
                                image.quality() > 0,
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
            Culture1Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, Culture1Clock.STILL, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false, false);
                }
            }
        }
    }

    private static void draw(Culture1Mesh mesh, Matrix4f frame, Culture1Clock.Frame w, Vector3f sun, float sky, float block, boolean bend, boolean pearls) {
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.setSampler("GrainMap", ASSET.texture(24));
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        int group = -1;

        for (Culture1Mesh.Range range : mesh.rigid) {
            if (range.material() < 28) {
                if (range.group() != group) {
                    group = range.group();
                    s.safeGetUniform("ModelViewMat").set(group == 0 ? frame : Culture1Pose.append(new Matrix4f(frame), group, w.phase()));
                }

                int m = range.material();
                float[] c = mesh.colors[m];
                s.safeGetUniform("Mode").set(m < 12 ? 0 : 1);
                s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
                s.setSampler("BaseMap", ASSET.texture(m < 12 ? m : 0));
                s.setSampler("OrmMap", ASSET.texture(m < 12 ? m + 12 : 12));
                s.apply();
                range.mesh().riftRange(range.first(), range.count());
            }
        }

        s.safeGetUniform("ModelViewMat").set(frame);
        mesh.prepareField(frame, w, bend, pearls);
        s.safeGetUniform("Mode").set(3);
        s.apply();
        mesh.fieldDraw(false);

        try {
            pane(mesh, frame, false, true);
            pane(mesh, frame, false, false);
            s.safeGetUniform("Mode").set(3);
            s.apply();
            alpha();
            mesh.fieldDraw(true);
            pane(mesh, frame, true, false);
            pane(mesh, frame, true, true);
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
        }
    }

    private static void alpha() {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(1, 771, 1, 771);
        RenderSystem.depthMask(false);
    }

    private static void pane(Culture1Mesh mesh, Matrix4f frame, boolean near, boolean liner) {
        Culture1Mesh.Range r = mesh.rigid.get(liner ? 1 : 0);
        float[] c = mesh.film[r.material()];
        s.safeGetUniform("Mode").set(2);
        s.safeGetUniform("FilmSide").set((near ? 1 : -1) * (frame.determinant3x3() < 0.0F ? -1 : 1));
        s.safeGetUniform("FilmColor").set(c[0], c[1], c[2], c[3]);
        s.safeGetUniform("FilmFinish").set(c[4], c[5], liner ? 1.0F : 0.0F);
        s.apply();
        alpha();
        int span = liner ? 240 : 576;
        int skin = 12 * span;
        r.mesh().riftRange(r.first(), skin + span);
        if (!liner) {
            r.mesh().riftRange(r.first() + 25 * span, span);
        }
    }
}

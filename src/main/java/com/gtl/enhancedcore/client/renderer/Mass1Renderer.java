// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.Mass1Clock;
import com.gtl.enhancedcore.common.structure.Mass1Collider;
import com.gtl.enhancedcore.common.structure.Mass1Pose;
import com.gtl.enhancedcore.common.structure.Mass1Site;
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
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT},
    bus = Bus.MOD
)
public final class Mass1Renderer {
    private static final int N = 21;
    private static final int GRAIN = 42;
    private static final int PHOTO = 43;
    private static final int PLASMA = 44;
    private static final Asset<Mass1Mesh> ASSET = new Asset<>(Mass1Mesh::new, m -> {}, 45, maps());
    private static ShaderInstance s;

    private static Spec[] maps() {
        Spec[] maps = new Spec[45];

        for (int i = 0; i < maps.length; i++) {
            String mat = i == 44
                ? "plasma"
                : (i == 43 ? "basin" : (i == 42 ? "grain" : Mass1Mesh.MATERIALS[i % 21].toLowerCase(Locale.ROOT) + (i >= 21 ? "_orm" : "")));
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/a_mass_fabricator/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i >= 21 && i < 43 ? '聘' : '豃', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("mass_fabricator_am1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("AM-1 renderer not available, leaving original AM-1 blocks", var2);
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 721L) {
                return true;
            }
        }

        return false;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Mass1Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Mass1Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Mass1Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        Mass1Mesh mesh = ASSET.model();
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
                                quality > 0 && !IGTLRenderDisabled.isRenderDisabled(site.machine),
                                site.visualFluid() == 2
                            );
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion m = image.motion;
                    if (m.phase() == 721L && Mass1Clock.valid(m.count()) && image.visible(e)) {
                        Mass1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin();
                            if (!level.hasChunkAt(lightPos)) {
                                lightPos = BlockPos.containing(eye);
                            }

                            Mass1Clock.Frame w = Mass1Clock.frame(m.has(1), m.event(), m.count(), now, pt);
                            draw(
                                mesh,
                                image.frame(view, eye),
                                w,
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, lightPos) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, lightPos) / 15.0F,
                                image.quality() > 0,
                                m.has(16)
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
            Mass1Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, Mass1Clock.STANDBY, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false, false);
                }
            }
        }
    }

    private static void draw(Mass1Mesh mesh, Matrix4f frame, Mass1Clock.Frame w, Vector3f sun, float sky, float block, boolean fx, boolean gold) {
        s.safeGetUniform("ModelViewMat").set(frame);
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.setSampler("GrainMap", ASSET.texture(42));
        float[][] animated = new float[mesh.keys.size()][5];
        int fi = (int)w.frame();
        float sub = w.frame() - fi;
        float[] shift = new float[7];

        for (int i = 1; i < shift.length; i++) {
            shift[i] = Mass1Pose.offset(i, w);
        }

        for (int j = 0; j < animated.length; j++) {
            float[][] kk = mesh.keys.get(j);

            for (int k = 0; k < 5; k++) {
                float base = kk[312][k];
                animated[j][k] = base + w.amount() * (kk[fi][k] + sub * (kk[fi + 1][k] - kk[fi][k]) - base);
            }
        }

        for (int i = 0; i < 3; i++) {
            int k = mesh.tracks.indexOf("Pool" + i);
            if (k >= 0) {
                animated[k][0] = Mass1Pose.volume(i, w);
            }
        }

        s.safeGetUniform("WindowAlpha").set(mesh.glassAlpha);
        float[][] colors = gold ? mesh.plasma : mesh.color;

        for (int layer = 0; layer <= 2; layer++) {
            try {
                for (Mass1Mesh.Range r : mesh.ranges) {
                    int m = r.material();
                    int track = r.group() - 7;
                    boolean field = track >= 0;
                    boolean glass = m == 24;
                    boolean innerGlow = field && (Mass1Mesh.MATERIALS[m].equals("Veil") || Mass1Mesh.MATERIALS[m].equals("Snow"));
                    if (layer == (glass ? 2 : (innerGlow ? 1 : 0)) && (!innerGlow || fx)) {
                        int mode = m < 21 ? 0 : (glass ? 4 : (innerGlow ? 3 : (m == 25 ? 2 : 1)));
                        s.safeGetUniform("Mode").set(mode);
                        s.safeGetUniform("Morph").set(field ? 1 : 0);
                        if (field) {
                            float[] v = animated[track];
                            s.safeGetUniform("Weights").set(v[0], v[1], v[2], v[3]);
                            s.safeGetUniform("Pulse").set(v[4]);
                        }

                        s.safeGetUniform("Travel").set(0.0F, field ? 0.0F : shift[r.group()], 0.0F);
                        float[] c = colors[m];
                        s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
                        s.setSampler("BaseMap", ASSET.texture(m < 21 ? m : (mode == 2 ? (gold ? 44 : 43) : 0)));
                        s.setSampler("OrmMap", ASSET.texture(m < 21 ? m + 21 : 21));
                        s.apply();
                        if (layer == 1) {
                            RenderSystem.enableBlend();
                            RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                            RenderSystem.depthMask(false);
                        } else if (layer == 2) {
                            RenderSystem.enableBlend();
                            RenderSystem.blendFuncSeparate(1, 771, 1, 771);
                            RenderSystem.depthMask(false);
                        } else {
                            RenderSystem.disableBlend();
                            RenderSystem.depthMask(true);
                        }

                        r.mesh().riftRange(r.first(), r.count());
                    }
                }
            } finally {
                if (layer != 0) {
                    RenderSystem.disableBlend();
                    RenderSystem.depthMask(true);
                }
            }
        }
    }
}

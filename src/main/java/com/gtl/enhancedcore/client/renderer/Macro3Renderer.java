// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.common.structure.Macro3Collider;
import com.gtl.enhancedcore.common.structure.Macro3Site;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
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
public final class Macro3Renderer {
    private static final Asset<Macro3Mesh> ASSET = new Asset<>(Macro3Mesh::new, m -> {}, 22, maps());
    private static ShaderInstance s;

    private static Spec[] maps() {
        Spec[] maps = new Spec[22];

        for (int i = 0; i < 22; i++) {
            String mat = i >= 19
                ? new String[]{"photosphere", "mantle", "fissure"}[i - 19]
                : (i == 18 ? "grain" : Macro3Mesh.MATERIALS[i % 9].toLowerCase(Locale.ROOT) + (i >= 9 ? "_orm" : ""));
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/macro_atomic_resonant_fragment_stripper/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i >= 9 && i < 19 ? '聘' : '豃', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("macro_resonance_mr3"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("MR-3 renderer not available, leaving original MR-3 blocks", var2);
        }
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Macro3Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Macro3Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            boolean fx = GalaxyEffectSettings.quality() > 0;

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Macro3Site site : sites) {
                    if (site.site != null
                        && site.formed()
                        && !site.machine.getHolder().self().isRemoved()
                        && !IGTLRenderDisabled.isRenderDisabled(site.machine)
                        && MachineView.visible(e, site.bounds)) {
                        Macro3Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            Matrix4f frame = new Matrix4f();
                            GiantMachinePass.worldFrame(frame, view, eye, site.site.origin(), site.site.basis());
                            float[] w = site.weights(now, pt);
                            float day = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
                            float sky = day * level.getBrightness(LightLayer.SKY, site.site.origin()) / 15.0F;
                            float block = level.getBrightness(LightLayer.BLOCK, site.site.origin()) / 15.0F;
                            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
                            draw(mesh, frame, w, sun, sky, block, fx, site.stripping());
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
            Macro3Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(
                        m,
                        frame,
                        new float[]{0.0F, 72.0F},
                        new Vector3f(-0.3F, 0.83F, 0.41F).normalize(),
                        1.0F,
                        0.0F,
                        GalaxyEffectSettings.quality() > 0,
                        false
                    );
                }
            }
        }
    }

    private static void draw(Macro3Mesh mesh, Matrix4f frame, float[] w, Vector3f sun, float sky, float block, boolean fx, boolean stripping) {
        s.safeGetUniform("ModelViewMat").set(frame);
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, fx ? 1.0F : 0.0F);
        s.setSampler("GrainMap", ASSET.texture(18));
        float[][] animated = new float[mesh.keys.size()][5];
        int fi = (int)w[1];
        float sub = w[1] - fi;

        for (int j = 0; j < animated.length; j++) {
            float[][] kk = mesh.keys.get(j);
            String key = mesh.tracks.get(j);
            float gain = w[0] * (!stripping && key.equals("Corona") ? 0.4F : 1.0F);

            for (int k = 0; k < 5; k++) {
                animated[j][k] = kk[16][k] + gain * (kk[fi][k] + sub * (kk[fi + 1][k] - kk[fi][k]) - kk[16][k]);
            }
        }

        for (int layer = 0; layer < 3; layer++) {
            boolean add = layer == 2;
            if (add) {
                RenderSystem.depthMask(false);
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(1, 1, 0, 1);
            }

            try {
                for (Macro3Mesh.Range r : mesh.ranges) {
                    int m = r.material();
                    boolean field = r.group() >= 4;
                    String group = field ? mesh.tracks.get(r.group() - 4) : "";
                    boolean heart = field && (group.equals("SolarHeart") || group.equals("Corona"));
                    if ((!field || (fx || heart) && (stripping || !group.contains(".Grains"))) && layer == (field && !heart ? 2 : 0)) {
                        int mode = m < 9 ? 0 : (heart && m >= 9 && m <= 11 ? 4 : (field && !heart ? 3 : 1));
                        s.safeGetUniform("Mode").set(mode);
                        s.safeGetUniform("Morph").set(field ? 1 : 0);
                        if (field) {
                            float[] v = animated[r.group() - 4];
                            s.safeGetUniform("Weights").set(v[0], v[1], v[2], v[3]);
                            s.safeGetUniform("Pulse").set(v[4]);
                        }

                        s.safeGetUniform("Travel").set(field ? 0.0F : Macro3Site.offset(r.group(), 0, w), field ? 0.0F : Macro3Site.offset(r.group(), 1, w));
                        if (mode == 4) {
                            s.setSampler("EmissionMap", ASSET.texture(19 + m - 9));
                        }

                        float[] c = mesh.color[m];
                        s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
                        s.setSampler("BaseMap", ASSET.texture(m < 9 ? m : 0));
                        s.setSampler("OrmMap", ASSET.texture(m < 9 ? m + 9 : 9));
                        s.apply();
                        if (add) {
                            RenderSystem.enableBlend();
                            RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                            RenderSystem.depthMask(false);
                        } else if (layer == 1) {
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

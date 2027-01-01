// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.common.structure.RiftSite;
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
public final class SkeletonRiftRenderer {
    private static final Asset<SkeletonRiftMesh> ASSET = new Asset<>(SkeletonRiftMesh::new, m -> {}, 18, maps());
    private static ShaderInstance s;

    private static Spec[] maps() {
        Spec[] maps = new Spec[18];

        for (int i = 0; i < 18; i++) {
            String mat = i == 17 ? "lensedspace" : (i == 16 ? "grain" : SkeletonRiftMesh.MATERIALS[i % 8].toLowerCase(Locale.ROOT) + (i >= 8 ? "_orm" : ""));
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/skeleton_shift_rift_engine/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i >= 8 && i != 17 ? '聘' : '豃', 8, i == 17);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("skeleton_rift"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("SR-1.1 renderer not available, leaving SR-1 blocks", var2);
        }
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, RiftSite[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            boolean fx = GalaxyEffectSettings.quality() > 0;

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (RiftSite site : sites) {
                    if (site.site != null
                        && site.formed()
                        && !site.machine.getHolder().self().isRemoved()
                        && !IGTLRenderDisabled.isRenderDisabled(site.machine)
                        && MachineView.visible(e, site.bounds)) {
                        SkeletonRiftMesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            Matrix4f frame = new Matrix4f();
                            GiantMachinePass.worldFrame(frame, view, eye, site.site.origin(), site.site.basis());
                            float[] w = site.weights(now, pt);
                            float day = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
                            float sky = day * level.getBrightness(LightLayer.SKY, site.site.origin()) / 15.0F;
                            float block = level.getBrightness(LightLayer.BLOCK, site.site.origin()) / 15.0F;
                            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
                            draw(mesh, frame, w, sun, sky, block, fx);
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
            SkeletonRiftMesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(
                        m,
                        frame,
                        new float[]{0.0F, 0.5F, 0.41F, 0.5F, 0.455F},
                        new Vector3f(-0.3F, 0.83F, 0.41F).normalize(),
                        1.0F,
                        0.0F,
                        GalaxyEffectSettings.quality() > 0
                    );
                }
            }
        }
    }

    private static void draw(SkeletonRiftMesh mesh, Matrix4f frame, float[] w, Vector3f sun, float sky, float block, boolean fx) {
        s.safeGetUniform("ModelViewMat").set(frame);
        s.safeGetUniform("Weights").set(w[0], w[1], w[2], w[3]);
        s.safeGetUniform("Pulse").set(w[4]);
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, fx ? 1.0F : 0.0F);
        s.setSampler("GrainMap", ASSET.texture(16));

        for (int layer = 0; layer < (fx ? 2 : 1); layer++) {
            boolean add = layer == 1;
            if (add) {
                RenderSystem.depthMask(false);
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(1, 1, 0, 1);
            }

            try {
                for (SkeletonRiftMesh.Range r : mesh.ranges) {
                    int m = r.material();
                    boolean field = r.group() == 7;
                    boolean glow = m >= 10 && m <= 16;
                    if (glow == add && (!field || fx)) {
                        int mode = m < 8 ? 0 : (m == 17 ? 2 : (m == 18 ? 3 : 1));
                        s.safeGetUniform("Mode").set(mode);
                        s.safeGetUniform("Morph").set(field ? 1 : 0);
                        s.safeGetUniform("Slide").set(field ? 0.0F : RiftSite.offset(r.group(), w));
                        float[] c = mesh.color[m];
                        s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
                        s.setSampler("BaseMap", ASSET.texture(m == 17 ? 17 : (m < 8 ? m : 0)));
                        s.setSampler("OrmMap", ASSET.texture(m < 8 ? m + 8 : 8));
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
            } finally {
                if (add) {
                    RenderSystem.disableBlend();
                    RenderSystem.depthMask(true);
                }
            }
        }
    }
}

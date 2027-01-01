// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.Stellar2Clock;
import com.gtl.enhancedcore.common.structure.Stellar2Collider;
import com.gtl.enhancedcore.common.structure.Stellar2Pose;
import com.gtl.enhancedcore.common.structure.Stellar2Site;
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
public final class Stellar2Renderer {
    private static final int N = 19;
    private static final int GRAIN = 38;
    private static final int PHOTO = 39;
    private static final Asset<Stellar2Mesh> ASSET = new Asset<>(Stellar2Mesh::new, m -> {}, 40, maps());
    private static ShaderInstance s;

    private static Spec[] maps() {
        Spec[] maps = new Spec[40];

        for (int i = 0; i < maps.length; i++) {
            String mat = i == 39 ? "photosphere" : (i == 38 ? "grain" : Stellar2Mesh.MATERIALS[i % 19].toLowerCase(Locale.ROOT) + (i >= 19 ? "_orm" : ""));
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/star_ultimate_material_forge_factory/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i >= 19 && i != 39 ? '聘' : '豃', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("stellar_forge_sf2"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("SF-2 renderer not available, leaving original SF-2 blocks", var2);
        }
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Stellar2Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Stellar2Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Stellar2Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        Stellar2Mesh mesh = ASSET.model();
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
                                quality > 0 && !IGTLRenderDisabled.isRenderDisabled(site.machine)
                            );
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion m = image.motion;
                    if (m.phase() == 720L && Stellar2Clock.valid(m.count()) && image.visible(e)) {
                        Stellar2Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin();
                            if (!level.hasChunkAt(lightPos)) {
                                lightPos = BlockPos.containing(eye);
                            }

                            Stellar2Clock.Frame w = Stellar2Clock.frame(m.has(1), m.event(), m.count(), now, pt);
                            draw(
                                mesh,
                                image.frame(view, eye),
                                w,
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, lightPos) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, lightPos) / 15.0F,
                                image.quality() > 0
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
            Stellar2Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, Stellar2Clock.STANDBY, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false);
                }
            }
        }
    }

    private static void draw(Stellar2Mesh mesh, Matrix4f frame, Stellar2Clock.Frame w, Vector3f sun, float sky, float block, boolean fx) {
        s.safeGetUniform("ModelViewMat").set(frame);
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.setSampler("GrainMap", ASSET.texture(38));
        float[][] animated = new float[mesh.keys.size()][5];
        int fi = (int)w.frame();
        float sub = w.frame() - fi;
        float[] shift = new float[4];

        for (int i = 1; i < 4; i++) {
            shift[i] = Stellar2Pose.offset(i, w);
        }

        for (int j = 0; j < animated.length; j++) {
            float[][] kk = mesh.keys.get(j);

            for (int k = 0; k < 5; k++) {
                float base = kk[312][k];
                animated[j][k] = base + w.amount() * (kk[fi][k] + sub * (kk[fi + 1][k] - kk[fi][k]) - base);
            }
        }

        for (int layer = 0; layer <= 1; layer++) {
            boolean add = layer == 1;

            try {
                for (Stellar2Mesh.Range r : mesh.ranges) {
                    int m = r.material();
                    boolean field = r.group() >= 4;
                    int track = r.group() - 4;
                    boolean spray = field && mesh.tracks.get(track).startsWith("Spray");
                    if (add == spray && (!spray || fx)) {
                        int mode = m < 19 ? 0 : (spray ? 3 : (m == 32 ? 2 : 1));
                        s.safeGetUniform("Mode").set(mode);
                        s.safeGetUniform("Morph").set(field ? 1 : 0);
                        if (field) {
                            float[] v = animated[track];
                            s.safeGetUniform("Weights").set(v[0], v[1], v[2], v[3]);
                            s.safeGetUniform("Pulse").set(v[4]);
                        }

                        s.safeGetUniform("Travel").set(0.0F, field ? 0.0F : shift[r.group()], 0.0F);
                        float[] c = mesh.color[m];
                        s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3]);
                        s.setSampler("BaseMap", ASSET.texture(m < 19 ? m : (mode == 2 ? 39 : 0)));
                        s.setSampler("OrmMap", ASSET.texture(m < 19 ? m + 19 : 19));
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

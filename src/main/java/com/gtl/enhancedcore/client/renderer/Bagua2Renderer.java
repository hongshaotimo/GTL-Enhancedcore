// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.Bagua2Clock;
import com.gtl.enhancedcore.common.structure.Bagua2Collider;
import com.gtl.enhancedcore.common.structure.Bagua2Pose;
import com.gtl.enhancedcore.common.structure.Bagua2Site;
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
public final class Bagua2Renderer {
    private static final int N = 11;
    private static final int GRAIN = 22;
    private static final Asset<Bagua2Mesh> ASSET = new Asset<>(Bagua2Mesh::new, Bagua2Renderer::install, 23, maps());
    private static ShaderInstance s;
    private static Bagua2Mesh streamOwner;

    private static void install(Bagua2Mesh next) {
        Bagua2Mesh retiring = streamOwner;
        streamOwner = next;
        if (retiring != null && retiring != next) {
            retiring.close();
        }
    }

    private static Spec[] maps() {
        Spec[] maps = new Spec[23];

        for (int i = 0; i < maps.length; i++) {
            String mat = i == 22 ? "grain" : Bagua2Mesh.MAT[i % 11].toLowerCase(Locale.ROOT) + (i >= 11 ? "_orm" : "");
            ResourceLocation file = GTLEnhancedcore.id("textures/formed/fuxi_bagua_heaven_forging_furnace/" + mat + ".png");
            maps[i] = new Spec(file, 0, 0, i < 11 ? '豃' : '聘', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        s = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("bagua_forge_fx2"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), p -> {
                s = p;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("FX-2 renderer not available, leaving original FX-2 blocks", var2);
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 726L) {
                return true;
            }
        }

        return false;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Bagua2Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        if (s != null && mc.level != null && Bagua2Collider.ready()) {
            ClientLevel level = mc.level;
            Vec3 eye = e.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();
            float daylight = level.dimensionType().hasSkyLight() ? level.getSkyDarken(pt) : 0.0F;
            int quality = GalaxyEffectSettings.quality();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Bagua2Site site : sites) {
                    if (site.formed() && !site.machine.getHolder().self().isRemoved() && MachineView.visible(e, site.bounds)) {
                        Bagua2Mesh mesh = ASSET.model();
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
                                !site.motion().has(2)
                            );
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion m = image.motion;
                    if (m.phase() == 726L && Bagua2Clock.valid(m.count()) && image.visible(e)) {
                        Bagua2Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            pass.begin(s, e.getProjectionMatrix(), light);
                            BlockPos lightPos = image.shape.origin();
                            if (level.getChunkSource().getChunkNow(lightPos.getX() >> 4, lightPos.getZ() >> 4) == null) {
                                lightPos = BlockPos.containing(eye);
                            }

                            Bagua2Clock.Frame w = Bagua2Clock.at(m, now, pt);
                            draw(
                                mesh,
                                image.frame(view, eye),
                                w,
                                sun,
                                daylight * level.getBrightness(LightLayer.SKY, lightPos) / 15.0F,
                                level.getBrightness(LightLayer.BLOCK, lightPos) / 15.0F,
                                image.quality() > 0,
                                !m.has(2)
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
            Bagua2Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(s, projection, 1.0F);
                    draw(m, frame, Bagua2Clock.STILL, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false, false);
                }
            }
        }
    }

    private static void draw(Bagua2Mesh mesh, Matrix4f frame, Bagua2Clock.Frame w, Vector3f sun, float sky, float block, boolean high, boolean optical) {
        s.safeGetUniform("SunVS").set(sun);
        s.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        s.setSampler("GrainMap", ASSET.texture(22));
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        int group = -1;
        float active = optical ? w.intensity() : 0.0F;

        for (Bagua2Mesh.Range range : mesh.rigid) {
            if (range.group() != group) {
                group = range.group();
                s.safeGetUniform("ModelViewMat").set(group == 0 ? frame : Bagua2Pose.append(new Matrix4f(frame), group, w));
            }

            int m = range.material();
            float[] c = mesh.colors[m];
            s.safeGetUniform("Mode").set(m < 11 ? 0 : 1);
            s.safeGetUniform("Emission").set(c[0], c[1], c[2], c[3] * active);
            s.setSampler("BaseMap", ASSET.texture(m < 11 ? m : 0));
            s.setSampler("OrmMap", ASSET.texture(m < 11 ? m + 11 : 11));
            s.apply();
            range.mesh().riftRange(range.first(), range.count());
        }

        if (optical && w.intensity() != 0.0F) {
            s.safeGetUniform("ModelViewMat").set(frame);
            mesh.prepareField(frame, w, high);
            s.safeGetUniform("Mode").set(3);
            s.apply();
            mesh.fieldDraw(false);

            try {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(1, 771, 1, 771);
                RenderSystem.depthMask(false);
                mesh.fieldDraw(true);
            } finally {
                RenderSystem.disableBlend();
                RenderSystem.depthMask(true);
            }
        }
    }
}

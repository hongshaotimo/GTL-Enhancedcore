// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.common.structure.Te1Clock;
import com.gtl.enhancedcore.common.structure.Te1Collider;
import com.gtl.enhancedcore.common.structure.Te1Frame;
import com.gtl.enhancedcore.common.structure.Te1Pose;
import com.gtl.enhancedcore.common.structure.Te1Views;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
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
import org.joml.Quaternionf;
import org.joml.Vector3f;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT},
    bus = Bus.MOD
)
public final class Te1Renderer {
    private static final int METALS = 16;
    private static final Asset<Te1Mesh> ASSET = new Asset<>(Te1Mesh::new, m -> {}, 33, maps());
    private static ShaderInstance shader;
    private static final boolean AUDIT = Boolean.getBoolean("gtl.enhancedcore.te1VisualAudit");
    private static volatile Te1Renderer.DrawReceipt lastWorld;

    public static Te1Renderer.DrawReceipt lastWorld() {
        return lastWorld;
    }

    private static Spec[] maps() {
        Spec[] maps = new Spec[33];

        for (int i = 0; i < maps.length; i++) {
            String name = i == 32 ? "grain" : Te1Mesh.MATERIALS[i % 16].toLowerCase(Locale.ROOT) + (i < 16 ? "" : "_orm");
            maps[i] = new Spec(GTLEnhancedcore.id("textures/formed/titan_crip_earthbore/" + name + ".png"), 0, 0, i < 16 ? '豃' : '聘', 8, false);
        }

        return maps;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent e) {
        shader = null;

        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), GTLEnhancedcore.id("earthbore_te1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), s -> {
                shader = s;
                ASSET.enable();
                Te1Pose.warm();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("TE-1 shader unavailable; preserving native block geometry", var2);
        }
    }

    public static Asset<?> previewAsset() {
        return ASSET;
    }

    static void world(RenderLevelStageEvent e, Matrix4f view, Te1Views leases, float light) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (shader != null && level != null && Te1Collider.ready()) {
            long now = level.getGameTime();
            float partial = mc.isPaused() ? 0.0F : e.getPartialTick();
            Vec3 eye = e.getCamera().getPosition();
            Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Te1Frame f : leases.values()) {
                    if (now - f.tick <= 60L && MachineView.visible(e, f.bounds)) {
                        Te1Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            Placement p = f.placement;
                            BlockPos origin = p.origin();
                            Matrix4f mat = new Matrix4f();
                            GiantMachinePass.worldFrame(mat, view, eye, origin, p.basis());
                            pass.begin(shader, e.getProjectionMatrix(), light);
                            boolean loaded = level.hasChunkAt(origin);
                            boolean fx = f.effects && GalaxyEffectSettings.quality() > 0;
                            float day = level.dimensionType().hasSkyLight() ? level.getSkyDarken(partial) : 0.0F;
                            float sky = day * (loaded ? level.getBrightness(LightLayer.SKY, origin.above(130)) / 15.0F : 1.0F);
                            float block = loaded ? level.getBrightness(LightLayer.BLOCK, origin.above(12)) / 15.0F : 0.0F;
                            Te1Clock.State pose = f.pose(now, partial);
                            int visible = draw(mesh, pose, mat, sun, sky, block, fx);
                            if (AUDIT) {
                                BlockPos controller = origin.offset(p.x().multiply(40)).offset(p.y().multiply(2)).offset(p.z().multiply(51));
                                lastWorld = new Te1Renderer.DrawReceipt(
                                    level.dimension().location(),
                                    controller,
                                    now,
                                    f.rolling,
                                    fx,
                                    MachineShaders.shaderPack(),
                                    pose.phase(),
                                    Te1Pose.height(pose),
                                    visible
                                );
                            }
                        }
                    }
                }
            }
        }
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (shader != null && Te1Pose.ready()) {
            Te1Mesh mesh = ASSET.model();
            if (mesh != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    pass.begin(shader, projection, 1.0F);
                    draw(mesh, Te1Clock.State.IDLE, frame, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F, false);
                }
            }
        }
    }

    private static int draw(Te1Mesh mesh, Te1Clock.State pose, Matrix4f mat, Vector3f sun, float sky, float block, boolean fx) {
        ShaderInstance shader = Te1Renderer.shader;
        shader.safeGetUniform("SunVS").set(sun);
        shader.safeGetUniform("LightEnv").set(sky, block, fx ? 1.0F : 0.0F);
        shader.setSampler("GrainMap", ASSET.texture(32));
        float lift = Te1Pose.height(pose);
        float contact = (float)Te1Clock.checkedContact(pose);
        Matrix4f[] matrices = new Matrix4f[]{
            mat, new Matrix4f(mat).translate(0.0F, lift, 0.0F), new Matrix4f(mat).translate(0.0F, lift, 0.0F), new Matrix4f(mat).translate(0.0F, lift, 0.0F)
        };
        Quaternionf q = new Quaternionf();

        for (int g = 2; g < 4; g++) {
            matrices[g].rotate(Te1Pose.rotation(g, pose, q));
        }

        float[][] keys = null;
        int shown = 0;
        if (fx && contact > 0.001F && lift <= 1.45F) {
            float f = (float)Te1Clock.opticalFrame(pose);
            int i = (int)f;
            float d = f - i;
            keys = new float[mesh.keys.size()][4];

            for (int k = 0; k < keys.length; k++) {
                float[][] frame = mesh.keys.get(k);
                float[] w = keys[k];

                for (int m = 0; m < 4; m++) {
                    w[m] = frame[i][m] + d * (frame[i + 1][m] - frame[i][m]);
                }

                if (w[0] * contact > 0.002F) {
                    shown++;
                }
            }
        }

        for (int layer = 0; layer < (shown == 0 ? 1 : 3); layer++) {
            try {
                for (Te1Mesh.Range r : mesh.ranges) {
                    int g = r.group();
                    int m = r.material();
                    boolean morph = g >= 4;
                    boolean dust = morph && mesh.tracks.get(g - 4).startsWith("Rock") && m >= 20;
                    int intended = !morph ? 0 : (dust ? 1 : 2);
                    if (layer == intended) {
                        shader.safeGetUniform("ModelViewMat").set(morph ? mat : matrices[g]);
                        shader.safeGetUniform("Mode").set(m < 16 ? 0 : (!morph ? 1 : (dust ? 4 : 3)));
                        shader.safeGetUniform("Morph").set(morph ? 1 : 0);
                        if (morph) {
                            float[] w = keys[g - 4];
                            float gain = w[0] * contact;
                            if (gain <= 0.002F) {
                                continue;
                            }

                            shader.safeGetUniform("Weights").set(w[0], w[1], w[2], w[3]);
                            shader.safeGetUniform("Gain").set(gain);
                        }

                        float[] col = mesh.color[m];
                        shader.safeGetUniform("Emission").set(col[0], col[1], col[2], col[3]);
                        shader.setSampler("BaseMap", ASSET.texture(m < 16 ? m : 0));
                        shader.setSampler("OrmMap", ASSET.texture(m < 16 ? 16 + m : 16));
                        shader.apply();
                        if (layer == 2) {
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

        return shown;
    }

    public record DrawReceipt(
        ResourceLocation dimension,
        BlockPos controller,
        long tick,
        boolean running,
        boolean effects,
        boolean shaderPack,
        double phase,
        float plunge,
        int particleBatches
    ) {
    }
}

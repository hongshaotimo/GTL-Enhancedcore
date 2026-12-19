package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.HarmonyMotion;
import com.gtl.enhancedcore.common.structure.HarmonyShell;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HarmonyRenderer {
    private static ShaderInstance hardware, cosmos;
    private static HarmonyModel model;
    private static int parts;
    private static boolean failed, opticsFailed, rigid;
    private static long lastDraw;
    private static final long PREVIEW_START = System.nanoTime();

    public static final MachineResidency.Asset<HarmonyModel> RESIDENT = new MachineResidency.Asset<>(
            HarmonyModel::new, next -> {
                model = next;
            }, 1,
            Spec.rgba(GTLEnhancedcore.id("textures/eye_of_harmony.png"), 1536, 1024, false),
            Spec.rgba(GTLEnhancedcore.id("textures/eye_of_harmony_arms.png"), 4096, 4096, true),
            Spec.rgba(GTLEnhancedcore.id("textures/eye_of_harmony_population.png"), 4096, 4096, true),
            Spec.rgba(GTLEnhancedcore.id("textures/eye_of_harmony_turbulence.png"), 4096, 4096, true));

    private HarmonyRenderer() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        hardware = cosmos = null;
        failed = opticsFailed = false;
        if (!HarmonyShell.enabled()) return;
        var assets = event.getResourceProvider();
        var format = DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL;
        try {
            var source = GTLEnhancedcore.id("eye_of_harmony");
            event.registerShader(new ShaderInstance(assets, source, format), shader -> {
                parts = GL20.glGetUniformLocation(shader.getId(), "Parts[0]");
                if (parts >= 0) {
                    hardware = shader;
                    rigid = RigidMachinePass.compatible(source, shader.getId());
                    RESIDENT.enable();
                }
                else GTLEnhancedcore.LOGGER.error("Missing EH-2 Parts uniform");
            });
            event.registerShader(new ShaderInstance(assets, GTLEnhancedcore.id("eye_of_harmony_cosmos"), format),
                    shader -> cosmos = shader);
        } catch (IOException | RuntimeException e) {
            GTLEnhancedcore.LOGGER.error("Could not register EH-2 shaders", e);
        }
    }

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
    public static final class HarmonyLifetime {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            var level = Minecraft.getInstance().level;
            if (level != null) for (var eye : DraconicVolumes.of(level).eyes()) {
                if (eye.layout() == null) continue;
                eye.drive(level.getGameTime(), 0, detail(eye) > 0);
            }
        }
    }

    private static int detail(HarmonyShell eye) {
        return IGTLRenderDisabled.isRenderDisabled(eye.machine) ? 0 : GalaxyEffectSettings.quality();
    }

    static void world(RigidMachinePass pass, RenderLevelStageEvent event, Matrix4f view, HarmonyShell[] eyes, float light) {
        var camera = event.getCamera().getPosition();
        float partial = Minecraft.getInstance().isPaused() ? 0 : event.getPartialTick();
        for (var eye : eyes) {
            var layout = eye.layout();
            if (layout == null) continue;
            ShellClient.pair(eye);
            long tick = eye.machine.getLevel().getGameTime();
            int detail = detail(eye);
            float drive = eye.drive(tick, partial, detail > 0);
            if (!GiantMachinePass.visible(event, eye.machine, layout.bounds())) continue;
            var frame = new Matrix4f();
            GiantMachinePass.worldFrame(frame, view, camera, layout.placement().origin(), layout.basis());
            draw(pass, frame, layout.basis(), event.getProjectionMatrix(), light, tick, partial, drive, detail);
        }
        for (var image : ShellClient.images(Kind.EYE)) {
            if (!image.visible(event)) continue;
            long now = image.time();
            int detail = image.quality();
            float drive = image.eye.drive(now, partial, detail > 0, image.running());
            draw(pass, image.frame(view, camera), image.basis, event.getProjectionMatrix(), light, now, partial, drive, detail);
        }
    }

    public static void preview(Matrix4f view, Matrix4f basis, Matrix4f projection) {
        long nanos = System.nanoTime() - PREVIEW_START;
        draw(view, basis, projection, 1, nanos / 50_000_000L, nanos % 50_000_000L / 50_000_000f,
                0, GalaxyEffectSettings.quality());
    }

    public static void draw(Matrix4f view, Matrix4f basis, Matrix4f projection, float light,
                             long tick, float partial, float drive, int quality) {
        try (var pass = new RigidMachinePass()) {
            draw(pass, view, basis, projection, light, tick, partial, drive, quality);
        }
    }

    private static void draw(RigidMachinePass pass, Matrix4f view, Matrix4f basis, Matrix4f projection, float light,
                             long tick, float partial, float drive, int quality) {
        if (pass == null) {
            draw(view, basis, projection, light, tick, partial, drive, quality);
            return;
        }
        if (hardware == null || failed || RESIDENT.model() == null) return;
        model.submitted = false;
        opticsFailed = RESIDENT.failed() && !RESIDENT.complete();
        float seconds = (Math.floorMod(tick, HarmonyMotion.COSMOS) + partial) / 20f;
        try {
            pass.begin(hardware, projection, light, basis, quality, model.textures[0]);
            RigidMachinePass.apply(hardware, view, seconds, drive);
            MeshCoverage.prepare(view, projection, rigid);
            boolean visible = model.hardware(parts, view, projection, HarmonyMotion.frame(tick, partial));
            if (!visible || quality == 0 || cosmos == null || opticsFailed || !RESIDENT.complete()) return;
            pass.optics(cosmos, projection);
            cosmos.setSampler("Sampler0", model.textures[1]);
            cosmos.setSampler("Sampler1", model.textures[2]);
            cosmos.setSampler("Sampler2", model.textures[3]);
            cosmos.safeGetUniform("Quality").set((float) (quality - 1));
            RigidMachinePass.apply(cosmos, view, seconds, drive);
            boolean inside = projection.m33() == 0 && new Matrix4f(view).invert().getTranslation(new Vector3f())
                    .lengthSquared() < 35.5f * 35.5f;
            RenderSystem.enableCull();
            GL11.glFrontFace(view.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
            GL11.glCullFace(inside ? GL11.GL_FRONT : GL11.GL_BACK);
            model.sphere();
        } finally {
            if (model.submitted) lastDraw = System.nanoTime();
        }
    }
}

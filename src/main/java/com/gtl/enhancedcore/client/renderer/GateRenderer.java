package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.GateFrame;
import com.gtl.enhancedcore.common.structure.GateShell;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GateRenderer {
    private static ShaderInstance hardware, passage;
    private static GateModel model;
    private static int parts;
    private static boolean failed, opticsFailed, rigid;
    private static long lastDraw;
    private static final long PREVIEW_START = System.nanoTime();

    public static final MachineResidency.Asset<GateModel> RESIDENT = new MachineResidency.Asset<>(
            GateModel::new, next -> {
                model = next;
                GateShell.setClientReady(next != null);
            }, 1,
            Spec.rgb(GTLEnhancedcore.id("textures/door_of_create.png"), 3072, 2048, false, false),
            Spec.rgb(GTLEnhancedcore.id("textures/door_of_create_kingdom.png"), 2560, 4096, true, true),
            Spec.rgb(GTLEnhancedcore.id("textures/door_of_create_foam.png"), 2048, 2048, true, false),
            Spec.rgb(GTLEnhancedcore.id("textures/door_of_create_drift.png"), 2048, 2048, true, false));

    private GateRenderer() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        hardware = passage = null;
        failed = opticsFailed = false;
        if (!GateShell.enabled()) return;
        var assets = event.getResourceProvider();
        var format = DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL;
        try {
            var source = GTLEnhancedcore.id("door_of_create");
            event.registerShader(new ShaderInstance(assets, source, format), shader -> {
                parts = GL20.glGetUniformLocation(shader.getId(), "Parts[0]");
                if (parts >= 0) {
                    hardware = shader;
                    rigid = RigidMachinePass.compatible(source, shader.getId());
                    RESIDENT.enable();
                }
                else GTLEnhancedcore.LOGGER.error("Missing DC-1 Parts uniform");
            });
            event.registerShader(new ShaderInstance(assets, GTLEnhancedcore.id("door_of_create_passage"), format),
                    shader -> passage = shader);
        } catch (IOException | RuntimeException e) {
            GTLEnhancedcore.LOGGER.error("Could not register DC-1 shaders", e);
        }
    }

    private static int detail(GateShell gate) {
        return IGTLRenderDisabled.isRenderDisabled(gate.machine) ? 0 : GalaxyEffectSettings.quality();
    }

    static void world(RigidMachinePass pass, RenderLevelStageEvent event, Matrix4f view, GateShell[] gates, float light) {
        var camera = event.getCamera().getPosition();
        float partial = Minecraft.getInstance().isPaused() ? 0 : event.getPartialTick();
        for (var gate : gates) {
            var layout = gate.layout();
            if (layout == null) continue;
            long tick = gate.machine.getLevel().getGameTime();
            int detail = detail(gate);
            float drive = gate.frame(tick).drive(partial);
            if (!GiantMachinePass.visible(event, gate.machine, layout.bounds())) continue;
            var frame = new Matrix4f();
            GiantMachinePass.worldFrame(frame, view, camera, layout.placement().origin(), layout.basis());
            draw(pass, frame, layout.basis(), event.getProjectionMatrix(), light, tick, partial, drive, detail);
        }
        for (var image : ShellClient.images(Kind.GATE)) {
            if (!image.visible(event)) continue;
            long now = image.time();
            draw(pass, image.frame(view, camera), image.basis, event.getProjectionMatrix(), light, now, partial,
                    image.motion.gate().at(now).drive(partial), image.quality());
        }
    }

    public static void preview(Matrix4f view, Matrix4f basis, Matrix4f projection) {
        long nanos = System.nanoTime() - PREVIEW_START;
        draw(view, basis, projection, 1, nanos / 50_000_000L, nanos % 50_000_000L / 50_000_000f,
                1, GalaxyEffectSettings.quality());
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
        float seconds = GateFrame.seconds(tick, partial);
        try {
            pass.begin(hardware, projection, light, basis, quality, model.textures[0]);
            RigidMachinePass.apply(hardware, view, seconds, drive);
            MeshCoverage.prepare(view, projection, rigid);
            boolean visible = model.hardware(parts, view, projection, seconds, drive);
            if (!visible || quality == 0 || passage == null || opticsFailed || !RESIDENT.complete()) return;
            pass.optics(passage, projection);
            passage.setSampler("Sampler0", model.textures[1]);
            passage.setSampler("Sampler1", model.textures[2]);
            passage.setSampler("Sampler2", model.textures[3]);
            passage.safeGetUniform("Quality").set((float) (quality - 1));
            RigidMachinePass.apply(passage, view, seconds, drive);
            RenderSystem.disableCull();
            model.passage();
        } finally {
            if (model.submitted) lastDraw = System.nanoTime();
        }
    }
}

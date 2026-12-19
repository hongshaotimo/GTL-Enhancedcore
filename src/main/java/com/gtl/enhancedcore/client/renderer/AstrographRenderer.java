package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.AstrographMotion;
import com.gtl.enhancedcore.common.structure.AstrographShell;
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
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AstrographRenderer {
    private static ShaderInstance hardware, cosmos;
    private static AstrographModel model;
    private static AstrographResolve resolve;
    private static int parts;
    private static boolean failed, opticsFailed, rigid;
    private static long lastDraw;
    private static final long PREVIEW_START = System.nanoTime();

    public static final MachineResidency.Asset<AstrographModel> RESIDENT = new MachineResidency.Asset<>(
            AstrographModel::new, next -> {
                model = next;
                if (next == null && resolve != null) {
                    resolve.close();
                    resolve = null;
                } else if (next != null && resolve == null) resolve = new AstrographResolve();
            }, 2,
            Spec.rgba(GTLEnhancedcore.id("textures/arcanic_astrograph.png"), 3072, 2048, false),
            Spec.rgba(GTLEnhancedcore.id("textures/arcanic_astrograph_micro.png"), 3072, 2048, false),
            Spec.rgba(GTLEnhancedcore.id("textures/arcanic_astrograph_primum.png"), 4096, 4096, true),
            Spec.rgba(GTLEnhancedcore.id("textures/arcanic_astrograph_secundum.png"), 3072, 3072, true),
            Spec.rgba(GTLEnhancedcore.id("textures/arcanic_astrograph_jovian.png"), 4096, 2048, true));

    private AstrographRenderer() {}

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        hardware = cosmos = null;
        failed = opticsFailed = false;
        if (!AstrographShell.enabled()) return;
        var assets = event.getResourceProvider();
        var format = DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL;
        try {
            var source = GTLEnhancedcore.id("arcanic_astrograph");
            event.registerShader(new ShaderInstance(assets, source, format), shader -> {
                parts = GL20.glGetUniformLocation(shader.getId(), "Parts[0]");
                if (parts >= 0) {
                    hardware = shader;
                    rigid = RigidMachinePass.compatible(source, shader.getId());
                    RESIDENT.enable();
                }
                else GTLEnhancedcore.LOGGER.error("Missing AA-1 Parts uniform");
            });
            event.registerShader(new ShaderInstance(assets, GTLEnhancedcore.id("arcanic_astrograph_sky"), format),
                    shader -> cosmos = shader);
        } catch (IOException | RuntimeException e) {
            GTLEnhancedcore.LOGGER.error("Could not register AA-1 shaders", e);
        }
    }

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
    public static final class AstrographLifetime {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            var level = Minecraft.getInstance().level;
            if (level != null) for (var chart : DraconicVolumes.of(level).charts()) {
                if (chart.layout() == null) continue;
                if (!Minecraft.getInstance().isPaused()) chart.clientTick(level.getGameTime(), detail(chart) > 0);
            }
        }
    }

    private static int detail(AstrographShell chart) {
        return IGTLRenderDisabled.isRenderDisabled(chart.machine) ? 0 : Math.min(2, GalaxyEffectSettings.quality());
    }

    static void world(RigidMachinePass pass, RenderLevelStageEvent event, Matrix4f view, AstrographShell[] charts, float light) {
        var camera = event.getCamera().getPosition();
        float partial = Minecraft.getInstance().isPaused() ? 0 : event.getPartialTick();
        for (var chart : charts) {
            var layout = chart.layout();
            if (layout == null) continue;
            ShellClient.pair(chart);
            long tick = chart.machine.getLevel().getGameTime();
            int detail = detail(chart);
            if (!Minecraft.getInstance().isPaused()) chart.clientTick(tick, detail > 0);
            if (!GiantMachinePass.visible(event, chart.machine, layout.bounds())) continue;
            var frame = new Matrix4f();
            GiantMachinePass.worldFrame(frame, view, camera, layout.placement().origin(), layout.basis());
            draw(pass, frame, layout.basis(), event.getProjectionMatrix(), light, tick, partial,
                    chart.drive(), chart.compression(), chart.population(), detail);
        }
        for (var image : ShellClient.images(Kind.CHART)) {
            if (!image.visible(event)) continue;
            long now = image.time();
            int detail = Math.min(2, image.quality());
            if (!Minecraft.getInstance().isPaused()) image.chart.tick(now, detail > 0, image.running(),
                    image.motion.has(com.gtl.enhancedcore.common.structure.ShellImage.COMPRESS), image.motion.event());
            draw(pass, image.frame(view, camera), image.basis, event.getProjectionMatrix(), light, now, partial,
                    image.chart.drive(), image.chart.compression(), image.chart.population(), detail);
        }
    }

    public static void preview(Matrix4f view, Matrix4f basis, Matrix4f projection) {
        long nanos = System.nanoTime() - PREVIEW_START;
        draw(view, basis, projection, 1, nanos / 50_000_000L, nanos % 50_000_000L / 50_000_000f,
                0, 0, 0, Math.min(2, GalaxyEffectSettings.quality()));
    }

    public static void draw(Matrix4f view, Matrix4f basis, Matrix4f projection, float light,
                             long tick, float partial, float drive, float compression, float population, int quality) {
        try (var pass = new RigidMachinePass()) {
            draw(pass, view, basis, projection, light, tick, partial, drive, compression, population, quality);
        }
    }

    private static void draw(RigidMachinePass pass, Matrix4f view, Matrix4f basis, Matrix4f projection, float light,
                             long tick, float partial, float drive, float compression, float population, int quality) {
        if (pass == null) {
            draw(view, basis, projection, light, tick, partial, drive, compression, population, quality);
            return;
        }
        if (hardware == null || failed || RESIDENT.model() == null) return;
        model.submitted = false;
        opticsFailed = RESIDENT.failed() && !RESIDENT.complete();
        float seconds = (Math.floorMod(tick, AstrographMotion.COSMOS) + partial) / 20f;
        try {
            pass.begin(hardware, projection, 1, basis, quality, model.textures[0]);
            boolean hdr = resolve.begin(view, projection);
            try {
                hardware.setSampler("Sampler1", model.textures[1]);
                hardware.safeGetUniform("Daylight").set(light);
                RigidMachinePass.apply(hardware, view, seconds, drive);
                RenderSystem.enableCull();
                GL11.glFrontFace(view.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
                GL11.glCullFace(GL11.GL_BACK);
                MeshCoverage.prepare(view, projection, rigid);
                model.hardware(parts, view, projection, AstrographMotion.frame(tick, partial));
                if (quality == 0 || cosmos == null || opticsFailed || !RESIDENT.complete()) return;
                pass.optics(cosmos, projection);
                cosmos.setSampler("Sampler0", model.textures[2]);
                cosmos.setSampler("Sampler1", model.textures[3]);
                cosmos.setSampler("Sampler2", model.textures[4]);
                cosmos.safeGetUniform("Quality").set((float) quality);
                cosmos.safeGetUniform("Compression").set(compression);
                cosmos.safeGetUniform("Population").set(population);
                RigidMachinePass.apply(cosmos, view, seconds, drive);
                model.optics(view, quality);
            } finally {
                if (hdr) resolve.finish();
            }
        } catch (RuntimeException ex) {
            failed = true;
            GTLEnhancedcore.LOGGER.error("Could not draw AA-1; retaining actual structure blocks", ex);
        } finally {
            if (model.submitted) lastDraw = System.nanoTime();
        }
    }
}

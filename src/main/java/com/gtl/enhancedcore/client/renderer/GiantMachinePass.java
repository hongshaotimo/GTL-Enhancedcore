package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesVisual;
import com.gtl.enhancedcore.common.machine.FusionSeriesVisual;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.gtl.enhancedcore.common.structure.StellarForgeField;
import com.gtl.enhancedcore.client.renderer.machine.StellarForgeMachineRenderer;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

/** Opaque formed models. Only capture GL state once, and only if a shell is actually visible. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class GiantMachinePass implements AutoCloseable {
    private static final Matrix4f VIEW = new Matrix4f();
    // One optional pair for the whole fleet. Publish both together through the normal
    // upload queue, including JEI and resource reloads. Do not block a hull or its mask.
    private static final MachineResidency.Asset<Boolean> FINISH = new MachineResidency.Asset<>(
            unused -> Boolean.TRUE, ignored -> {}, 2,
            MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/ore_shop.png"), 4),
            MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/ore_metal.png"), 9));
    private static boolean late, materialPass, hasGeometry;
    private CelestialVfxState state;
    private int vao, buffer, active, bound, one, two, three;
    private ShaderInstance shader;

    GiantMachinePass() {}

    static boolean writingMaterials() { return materialPass; }

    // Local layouts and remote images can stay resident behind the camera. Only initiate
    // full-screen composition when a renderer has actually passed its visibility checks.
    static void submittingGeometry() { hasGeometry = true; }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            var level = Minecraft.getInstance().level;
            // Native glass has completed its own pass; do not add Q4 to the shadow pass.
            if (level != null && !MachineShaders.shadow() && !MachineShaders.shaderPack()) {
                Spq4Renderer.world(event, event.getPoseStack().last().pose(),
                        DraconicVolumes.of(level).factoryAttachments());
            }
            return;
        }
        boolean frame = stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
        if (!frame && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL && stage != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || MachineShaders.shadow()) return;
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            OrbitalRenderer.beginWingFrame();
            return;
        }
        var volumes = DraconicVolumes.of(mc.level);
        if (frame) {
            late = false;
            ShellClient.beginFrame();
            MachineResidency.prefetch(volumes);
            VIEW.set(event.getPoseStack().last().pose());
        } else {
            OrbitalRenderer.flushWingFrame();
            if (!late) return;
            late = false;
        }
        var reactors = FusionSeriesVisual.snapshot();
        var compressed = CompressedFusionSeriesVisual.snapshot();
        if (!ShellClient.any() && reactors.length == 0 && compressed.length == 0 && !DraconicCollapseEffects.present()
                && volumes.factoryAttachments().length == 0 && volumes.thrones().length == 0 && volumes.charts().length == 0
                && volumes.eyes().length == 0 && volumes.orbital().length == 0 && volumes.gates().length == 0
                && volumes.weatherAnchors().length == 0 && volumes.looms().length == 0 && volumes.stations().length == 0
                && volumes.terminals().length == 0 && volumes.presses().length == 0 && volumes.meridians().length == 0) return;

        boolean pack = MachineShaders.shaderPack();
        var pipeline = frame && pack ? MachineShaders.pipeline() : null;
        if (frame && pack) {
            // Keep unrecognised G-buffer layouts out of the native material pass.
            var world = pipeline == null ? null : pipeline.enhanced$beginMachines(event);
            if (world == null) {
                late = true;
                return;
            }
            event = world;
            materialPass = true;
            hasGeometry = false;
        }
        try {
            float light = DraconicFrameLighting.skyExposure(mc.level, event.getPartialTick(), !frame);
            shells(event, volumes, pack, light);
            FusionSeriesRenderer.draw(event, VIEW, reactors);
            CompressedFusionSeriesRenderer.draw(event, VIEW, compressed);
            DraconicCollapseEffects.world(event, VIEW, pack, !frame);
        } finally {
            materialPass = false;
            if (pipeline != null) pipeline.enhanced$endMachines(hasGeometry);
        }
    }

    private static void shells(RenderLevelStageEvent event, DraconicVolumes volumes, boolean pack, float light) {
        var looms = volumes.looms();
        var stations = volumes.stations();
        var terminals = volumes.terminals();
        var presses = volumes.presses();
        var meridians = volumes.meridians();
        var charts = volumes.charts();
        var eyes = volumes.eyes();
        var gates = volumes.gates();
        var weather = volumes.weatherAnchors();
        var thrones = volumes.thrones();
        var orbital = volumes.orbital();
        var attachments = volumes.factoryAttachments();
        try (var pass = new GiantMachinePass()) {
            if (looms.length > 0 || ShellClient.has(Kind.LOOM)) AggregationRenderer.render(pass, event, VIEW, looms, light);
            if (stations.length > 0 || ShellClient.has(Kind.STATION)) StellarVortexRenderer.renderWorld(pass, event, VIEW, stations, light);
            if (terminals.length > 0 || ShellClient.has(Kind.TERMINAL)) CausalityRenderer.renderWorld(pass, event, VIEW, terminals, light);
            if (presses.length > 0 || ShellClient.has(Kind.PRESS)) ImpulseRenderer.renderWorld(pass, event, VIEW, presses, light);
        }
        if (orbital.length > 0 || ShellClient.has(Kind.ORBITAL)) OrbitalRenderer.world(event, VIEW, orbital, light);
        if (attachments.length != 0) {
            FactoryAttachmentRenderer.world(event, VIEW, attachments);
            NeutronY1Renderer.world(event, VIEW, attachments);
            FourthBatchAttachments.world(event, VIEW, attachments);
            NanoForgeSeriesRenderer.world(event, VIEW, attachments);
            OreCenterRenderer.world(event, VIEW, attachments);
            EicV1Renderer.world(event, VIEW, attachments);
            if (pack) Spq4Renderer.world(event, VIEW, attachments);
        }
        if (meridians.length > 0 || ShellClient.has(Kind.MERIDIAN)) MeridianRenderer.renderWorld(event, VIEW, meridians, light);
        boolean chart = charts.length > 0 || ShellClient.has(Kind.CHART);
        boolean eye = eyes.length > 0 || ShellClient.has(Kind.EYE);
        boolean gate = gates.length > 0 || ShellClient.has(Kind.GATE);
        if (chart || eye || gate) {
            if (pack) {
                // Pack shaders retain the original per-draw isolation.
                if (chart) AstrographRenderer.world(null, event, VIEW, charts, light);
                if (eye) HarmonyRenderer.world(null, event, VIEW, eyes, light);
                if (gate) GateRenderer.world(null, event, VIEW, gates, light);
            } else try (var coverage = MeshCoverage.open(false); var pass = new RigidMachinePass()) {
                if (chart) AstrographRenderer.world(pass, event, VIEW, charts, light);
                if (eye) HarmonyRenderer.world(pass, event, VIEW, eyes, light);
                if (gate) GateRenderer.world(pass, event, VIEW, gates, light);
            }
        }
        if (weather.length > 0 || ShellClient.has(Kind.WEATHER)) WeatherAnchorRenderer.renderWorld(event, VIEW, weather, light);
        if (thrones.length > 0 || ShellClient.has(Kind.THRONE)) ThroneRenderer.renderWorld(event, VIEW, thrones, light);
        if (!StellarForgeRenderer.ready()) return;
        var camera = event.getCamera().getPosition();
        for (var machine : attachments) {
            if (!StellarForgeField.ID.equals(machine.getDefinition().getId()) ||
                    !(machine.getDefinition().getRenderer() instanceof StellarForgeMachineRenderer)) continue;
            ShellClient.claim(machine.getPos());
            if (!machine.isFormed() || !machine.getRecipeLogic().isWorking()) continue;
            var field = StellarForgeField.of(machine);
            if (!visible(event, machine, field.bounds())) continue;
            var model = new Matrix4f();
            worldFrame(model, VIEW, camera, field.placement().origin(), field.basis());
            StellarForgeRenderer.render(model, event.getProjectionMatrix(),
                    (machine.getLevel().getGameTime() + (double) event.getPartialTick()) / 20.0,
                    camera.distanceTo(field.placement().center()));
        }
        for (var image : ShellClient.images(Kind.FORGE)) {
            if (!image.visible(event)) continue;
            StellarForgeRenderer.render(image.frame(VIEW, camera), event.getProjectionMatrix(),
                    (image.time() + (double) event.getPartialTick()) / 20.0, camera.distanceTo(image.center));
        }
    }

    @SubscribeEvent
    public static void closeCoverage(GameShuttingDownEvent event) {
        if (RenderSystem.isOnRenderThread()) MeshCoverage.closeProgram();
        else RenderSystem.recordRenderCall(MeshCoverage::closeProgram);
    }

    // Caller-owned scratch keeps nested passes independent. Subtract in double before narrowing.
    static void worldFrame(Matrix4f target, Matrix4f view, Vec3 eye, BlockPos origin, Matrix4f basis) {
        worldFrame(target, view, eye, origin.getX() + .5, origin.getY() + .5, origin.getZ() + .5, basis);
    }

    static void worldFrame(Matrix4f target, Matrix4f view, Vec3 eye, double x, double y, double z, Matrix4f basis) {
        target.set(view).translate((float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z)).mul(basis);
    }

    // The level owns the loaded controllers. A center-distance cutoff can expose the bare
    // block structure while large parts of its shell are still well inside the view.
    static boolean visible(RenderLevelStageEvent event, MultiblockControllerMachine machine, AABB bounds) {
        if (bounds == null || !machine.isFormed() || machine.getHolder().self().isRemoved()
                || !MachineView.visible(event, bounds)) return false;
        ShellClient.claim(machine.getPos());
        return true;
    }

    void bind(ShaderInstance next, int texture, Matrix4f projection, float light) {
        if (shader == next) return;
        begin(next, projection, light);
        shader.setSampler("Sampler0", texture);
    }

    private static int binding(int unit) {
        GlStateManager._activeTexture(unit);
        return GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    }

    void begin(ShaderInstance next, Matrix4f projection, float light) {
        if (shader == next) return;
        if (state == null) {
            submittingGeometry();
            vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            buffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            active = GlStateManager._getActiveTexture();
            three = binding(GL13.GL_TEXTURE3);
            two = binding(GL13.GL_TEXTURE2);
            one = binding(GL13.GL_TEXTURE1);
            bound = binding(GL13.GL_TEXTURE0);
            state = new CelestialVfxState();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull(); // Double-sided GLB materials.
        } else shader.clear();
        shader = next;
        // RGBA16F stores 2 only on opaque self-lit surfaces. Ordinary and preview targets keep alpha 1.
        var optic = next.getUniform("OpticalSurface");
        if (optic != null) optic.set(materialPass ? 2f : 1f);
        var finish = next.getUniform("FinishReady");
        if (finish != null) {
            FINISH.enable();
            boolean mapped = FINISH.model() != null;
            finish.set(mapped ? 1f : 0f);
            next.setSampler("AlloyEnvironment", mapped ? FINISH.texture(0) : 0);
            next.setSampler("AlloyRelief", mapped ? FINISH.texture(1) : 0);
        }
        shader.safeGetUniform("Exposure").set(light);
        shader.safeGetUniform("ProjMat").set(projection);
    }

    @Override public void close() {
        if (state == null) return;
        try (var restore = state) {
            shader.clear();
        } finally {
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
            GlStateManager._activeTexture(GL13.GL_TEXTURE3);
            GlStateManager._bindTexture(three);
            GlStateManager._activeTexture(GL13.GL_TEXTURE2);
            GlStateManager._bindTexture(two);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(one);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(bound);
            GlStateManager._activeTexture(active);
        }
    }
}

package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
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
    private static boolean ready;
    private CelestialVfxState state;
    private int vao, buffer, active, bound;
    private ShaderInstance shader;

    GiantMachinePass() {}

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
        if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) OrbitalRenderer.flushWingFrame();
        if (!frame && !ready) return;
        var volumes = DraconicVolumes.of(mc.level);
        if (frame) {
            ShellClient.beginFrame();
            MachineResidency.prefetch(volumes);
        }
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
        if (attachments.length == 0 && !ShellClient.any() && thrones.length == 0 && charts.length == 0 && eyes.length == 0 && orbital.length == 0 && gates.length == 0 && weather.length == 0 && looms.length == 0 && stations.length == 0 && terminals.length == 0 && presses.length == 0 && meridians.length == 0) return;
        boolean pack = MachineShaders.shaderPack();
        // Oculus needs the original world matrix but draws only after its final composite.
        if (frame) {
            VIEW.set(event.getPoseStack().last().pose());
            ready = true;
        }
        if (!ready || frame == pack) return;
        ready = false;
        float light = DraconicFrameLighting.skyExposure(mc.level, event.getPartialTick(), pack);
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
            // Vanilla depth is ready and native glass still has its own translucent pass.
            // With a shader pack, reuse this pass only at the already established final composite.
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
        for (var image : ShellClient.images(Kind.FORGE)) {
            if (!image.visible(event)) continue;
            var camera = event.getCamera().getPosition();
            double seconds = (image.time() + event.getPartialTick()) / 20.0;
            try (var state = new CelestialVfxState()) {
                StellarForgeRenderer.render(image.frame(VIEW, camera), seconds, camera.distanceTo(image.center));
            }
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

    void begin(ShaderInstance next, Matrix4f projection, float light) {
        if (shader == next) return;
        if (state == null) {
            vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            buffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            active = GlStateManager._getActiveTexture();
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            state = new CelestialVfxState();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull(); // Double-sided GLB materials.
        } else shader.clear();
        shader = next;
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
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(bound);
            GlStateManager._activeTexture(active);
        }
    }
}

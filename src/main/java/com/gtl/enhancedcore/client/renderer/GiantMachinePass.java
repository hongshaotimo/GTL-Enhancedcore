// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineShaders.Pipeline;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.MeshCoverage.Frame;
import com.gtl.enhancedcore.client.renderer.celestial.CelestialVfxState;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesVisual;
import com.gtl.enhancedcore.common.machine.FusionSeriesVisual;
import com.gtl.enhancedcore.common.structure.AggregationShell;
import com.gtl.enhancedcore.common.structure.AstrographShell;
import com.gtl.enhancedcore.common.structure.CausalityShell;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.GateShell;
import com.gtl.enhancedcore.common.structure.HarmonyShell;
import com.gtl.enhancedcore.common.structure.ImpulseShell;
import com.gtl.enhancedcore.common.structure.MeridianShell;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.common.structure.StellarShell;
import com.gtl.enhancedcore.common.structure.ThroneShell;
import com.gtl.enhancedcore.common.structure.WeatherAnchorShell;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT}
)
public final class GiantMachinePass implements AutoCloseable {
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Asset<Boolean> FINISH = new Asset<>(
        unused -> Boolean.TRUE,
        ignored -> {},
        2,
        Spec.mip(GTLEnhancedcore.id("textures/formed/ore_shop.png"), 4),
        Spec.mip(GTLEnhancedcore.id("textures/formed/ore_metal.png"), 9)
    );
    private static boolean late;
    private static boolean materialPass;
    private static boolean hasGeometry;
    private CelestialVfxState state;
    private int vao;
    private int buffer;
    private int active;
    private int bound;
    private int one;
    private int two;
    private int three;
    private ShaderInstance shader;

    GiantMachinePass() {
    }

    static boolean writingMaterials() {
        return materialPass;
    }

    static void submittingGeometry() {
        hasGeometry = true;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        Stage stage = event.getStage();
        boolean frame = stage == Stage.AFTER_BLOCK_ENTITIES;
        if (frame || stage == Stage.AFTER_LEVEL || stage == Stage.AFTER_SKY) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && !MachineShaders.shadow()) {
                if (stage == Stage.AFTER_SKY) {
                    OrbitalRenderer.beginWingFrame();
                } else {
                    DraconicVolumes volumes = DraconicVolumes.of(mc.level);
                    if (frame) {
                        late = false;
                        ShellClient.beginFrame();
                        MachineResidency.prefetch(volumes);
                        VIEW.set(event.getPoseStack().last().pose());
                    } else {
                        OrbitalRenderer.flushWingFrame();
                        if (!late) {
                            return;
                        }

                        late = false;
                    }

                    FusionSeriesVisual[] reactors = FusionSeriesVisual.snapshot();
                    CompressedFusionSeriesVisual[] compressed = CompressedFusionSeriesVisual.snapshot();
                    if (ShellClient.any()
                        || reactors.length != 0
                        || compressed.length != 0
                        || DraconicCollapseEffects.present()
                        || volumes.factoryAttachments().length != 0
                        || volumes.thrones().length != 0
                        || volumes.charts().length != 0
                        || volumes.eyes().length != 0
                        || volumes.orbital().length != 0
                        || volumes.gates().length != 0
                        || volumes.weatherAnchors().length != 0
                        || volumes.looms().length != 0
                        || volumes.stations().length != 0
                        || volumes.culture1s().length != 0
                        || volumes.bagua2s().length != 0
                        || volumes.neutronAna2s().length != 0
                        || volumes.elevator22s().length != 0
                        || volumes.mixer1s().length != 0
                        || volumes.syphon1s().length != 0
                        || volumes.aep1s().length != 0
                        || volumes.spc21s().length != 0
                        || volumes.mass1s().length != 0
                        || volumes.stellar2s().length != 0
                        || !volumes.te1Views.isEmpty()
                        || !volumes.dt3Views.isEmpty()
                        || volumes.macro3s().length != 0
                        || volumes.quantum2s().length != 0
                        || volumes.scaling2s().length != 0
                        || volumes.copies().length != 0
                        || volumes.rifts().length != 0
                        || volumes.terminals().length != 0
                        || volumes.presses().length != 0
                        || volumes.meridians().length != 0) {
                        boolean pack = MachineShaders.shaderPack();
                        Pipeline pipeline = frame && pack ? MachineShaders.pipeline() : null;
                        if (frame && pack) {
                            RenderLevelStageEvent world = pipeline == null ? null : pipeline.enhanced$beginMachines(event);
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
                            if (pipeline != null) {
                                pipeline.enhanced$endMachines(hasGeometry);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void shells(RenderLevelStageEvent event, DraconicVolumes volumes, boolean pack, float light) {
        if (volumes.copies().length != 0) {
            ElementCopyRenderer.world(event, VIEW, volumes.copies(), light);
        }

        if (volumes.scaling2s().length != 0) {
            Scaling2Renderer.world(event, VIEW, volumes.scaling2s(), light);
        }

        if (volumes.culture1s().length != 0 || Culture1Renderer.remotePresent()) {
            Culture1Renderer.world(event, VIEW, volumes.culture1s(), light);
        }

        if (volumes.bagua2s().length != 0 || Bagua2Renderer.remotePresent()) {
            Bagua2Renderer.world(event, VIEW, volumes.bagua2s(), light);
        }

        if (volumes.neutronAna2s().length != 0 || NeutronAna2Renderer.remotePresent()) {
            NeutronAna2Renderer.world(event, VIEW, volumes.neutronAna2s(), light);
        }

        if (volumes.elevator22s().length != 0 || Elevator22Renderer.remotePresent()) {
            Elevator22Renderer.world(event, VIEW, volumes.elevator22s(), light);
        }

        if (volumes.mixer1s().length != 0 || Mixer1Renderer.remotePresent()) {
            Mixer1Renderer.world(event, VIEW, volumes.mixer1s(), light);
        }

        if (volumes.syphon1s().length != 0 || Syphon1Renderer.remotePresent()) {
            Syphon1Renderer.world(event, VIEW, volumes.syphon1s(), light);
        }

        if (volumes.aep1s().length != 0 || Aep1Renderer.remotePresent()) {
            Aep1Renderer.world(event, VIEW, volumes.aep1s(), light);
        }

        if (volumes.spc21s().length != 0 || Spc21Renderer.remotePresent()) {
            Spc21Renderer.world(event, VIEW, volumes.spc21s(), light);
        }

        if (volumes.mass1s().length != 0 || Mass1Renderer.remotePresent()) {
            Mass1Renderer.world(event, VIEW, volumes.mass1s(), light);
        }

        if (volumes.stellar2s().length != 0 || ShellClient.has(Kind.FORGE)) {
            Stellar2Renderer.world(event, VIEW, volumes.stellar2s(), light);
        }

        if (volumes.quantum2s().length != 0) {
            Quantum2Renderer.world(event, VIEW, volumes.quantum2s(), light);
        }

        if (!volumes.te1Views.isEmpty()) {
            Te1Renderer.world(event, VIEW, volumes.te1Views, light);
        }

        if (!volumes.dt3Views.isEmpty()) {
            Dt3Renderer.world(event, VIEW, volumes.dt3Views, light);
        }

        if (volumes.macro3s().length != 0) {
            Macro3Renderer.world(event, VIEW, volumes.macro3s(), light);
        }

        if (volumes.rifts().length != 0) {
            SkeletonRiftRenderer.world(event, VIEW, volumes.rifts(), light);
        }

        AggregationShell[] looms = volumes.looms();
        StellarShell[] stations = volumes.stations();
        CausalityShell[] terminals = volumes.terminals();
        ImpulseShell[] presses = volumes.presses();
        MeridianShell[] meridians = volumes.meridians();
        AstrographShell[] charts = volumes.charts();
        HarmonyShell[] eyes = volumes.eyes();
        GateShell[] gates = volumes.gates();
        WeatherAnchorShell[] weather = volumes.weatherAnchors();
        ThroneShell[] thrones = volumes.thrones();
        OrbitalMachineShell[] orbital = volumes.orbital();
        WorkableMultiblockMachine[] attachments = volumes.factoryAttachments();
        GiantMachinePass pass = new GiantMachinePass();

        try {
            if (looms.length > 0 || ShellClient.has(Kind.LOOM)) {
                AggregationRenderer.render(pass, event, VIEW, looms, light);
            }

            if (stations.length > 0 || ShellClient.has(Kind.STATION)) {
                StellarVortexRenderer.renderWorld(pass, event, VIEW, stations, light);
            }

            if (terminals.length > 0 || ShellClient.has(Kind.TERMINAL)) {
                CausalityRenderer.renderWorld(pass, event, VIEW, terminals, light);
            }

            if (presses.length > 0 || ShellClient.has(Kind.PRESS)) {
                ImpulseRenderer.renderWorld(pass, event, VIEW, presses, light);
            }
        } catch (Throwable var28) {
            try {
                pass.close();
            } catch (Throwable var25) {
                var28.addSuppressed(var25);
            }

            throw var28;
        }

        pass.close();
        if (orbital.length > 0 || ShellClient.has(Kind.ORBITAL)) {
            OrbitalRenderer.world(event, VIEW, orbital, light);
        }

        if (attachments.length != 0) {
            FactoryAttachmentRenderer.world(event, VIEW, attachments);
            NeutronY1Renderer.world(event, VIEW, attachments);
            FourthBatchAttachments.world(event, VIEW, attachments);
            NanoForgeSeriesRenderer.world(event, VIEW, attachments);
            OreCenterRenderer.world(event, VIEW, attachments);
            EicV1Renderer.world(event, VIEW, attachments);
        }

        if (meridians.length > 0 || ShellClient.has(Kind.MERIDIAN)) {
            MeridianRenderer.renderWorld(event, VIEW, meridians, light);
        }

        boolean chart = charts.length > 0 || ShellClient.has(Kind.CHART);
        boolean eye = eyes.length > 0 || ShellClient.has(Kind.EYE);
        boolean gate = gates.length > 0 || ShellClient.has(Kind.GATE);
        if (chart || eye || gate) {
            if (pack) {
                if (chart) {
                    AstrographRenderer.world(null, event, VIEW, charts, light);
                }

                if (eye) {
                    HarmonyRenderer.world(null, event, VIEW, eyes, light);
                }

                if (gate) {
                    GateRenderer.world(null, event, VIEW, gates, light);
                }
            } else {
                try (
                    Frame coverage = MeshCoverage.open(false);
                    RigidMachinePass passx = new RigidMachinePass();
                ) {
                    if (chart) {
                        AstrographRenderer.world(passx, event, VIEW, charts, light);
                    }

                    if (eye) {
                        HarmonyRenderer.world(passx, event, VIEW, eyes, light);
                    }

                    if (gate) {
                        GateRenderer.world(passx, event, VIEW, gates, light);
                    }
                }
            }
        }

        if (weather.length > 0 || ShellClient.has(Kind.WEATHER)) {
            WeatherAnchorRenderer.renderWorld(event, VIEW, weather, light);
        }

        if (thrones.length > 0 || ShellClient.has(Kind.THRONE)) {
            ThroneRenderer.renderWorld(event, VIEW, thrones, light);
        }
    }

    @SubscribeEvent
    public static void closeCoverage(GameShuttingDownEvent event) {
        if (RenderSystem.isOnRenderThread()) {
            MeshCoverage.closeProgram();
        } else {
            RenderSystem.recordRenderCall(MeshCoverage::closeProgram);
        }
    }

    static void worldFrame(Matrix4f target, Matrix4f view, Vec3 eye, BlockPos origin, Matrix4f basis) {
        worldFrame(target, view, eye, origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5, basis);
    }

    static void worldFrame(Matrix4f target, Matrix4f view, Vec3 eye, double x, double y, double z, Matrix4f basis) {
        target.set(view).translate((float)(x - eye.x), (float)(y - eye.y), (float)(z - eye.z)).mul(basis);
    }

    static boolean visible(RenderLevelStageEvent event, MultiblockControllerMachine machine, AABB bounds) {
        if (bounds != null && machine.isFormed() && !machine.getHolder().self().isRemoved() && MachineView.visible(event, bounds)) {
            ShellClient.claim(machine.getPos());
            return true;
        } else {
            return false;
        }
    }

    void bind(ShaderInstance next, int texture, Matrix4f projection, float light) {
        if (this.shader != next) {
            this.begin(next, projection, light);
            this.shader.setSampler("Sampler0", texture);
        }
    }

    private static int binding(int unit) {
        GlStateManager._activeTexture(unit);
        return GL11.glGetInteger(32873);
    }

    void begin(ShaderInstance next, Matrix4f projection, float light) {
        if (this.shader != next) {
            if (this.state == null) {
                submittingGeometry();
                this.vao = GL11.glGetInteger(34229);
                this.buffer = GL11.glGetInteger(34964);
                this.active = GlStateManager._getActiveTexture();
                this.three = binding(33987);
                this.two = binding(33986);
                this.one = binding(33985);
                this.bound = binding(33984);
                this.state = new CelestialVfxState();
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(515);
                RenderSystem.depthMask(true);
                RenderSystem.disableBlend();
                RenderSystem.disableCull();
            } else {
                this.shader.clear();
            }

            this.shader = next;
            Uniform optic = next.getUniform("OpticalSurface");
            if (optic != null) {
                optic.set(materialPass ? 2.0F : 1.0F);
            }

            Uniform finish = next.getUniform("FinishReady");
            if (finish != null) {
                FINISH.enable();
                boolean mapped = FINISH.model() != null;
                finish.set(mapped ? 1.0F : 0.0F);
                next.setSampler("AlloyEnvironment", mapped ? FINISH.texture(0) : 0);
                next.setSampler("AlloyRelief", mapped ? FINISH.texture(1) : 0);
            }

            this.shader.safeGetUniform("Exposure").set(light);
            this.shader.safeGetUniform("ProjMat").set(projection);
        }
    }

    @Override
    public void close() {
        if (this.state != null) {
            try (CelestialVfxState restore = this.state) {
                this.shader.clear();
            } finally {
                GlStateManager._glBindVertexArray(this.vao);
                GlStateManager._glBindBuffer(34962, this.buffer);
                GlStateManager._activeTexture(33987);
                GlStateManager._bindTexture(this.three);
                GlStateManager._activeTexture(33986);
                GlStateManager._bindTexture(this.two);
                GlStateManager._activeTexture(33985);
                GlStateManager._bindTexture(this.one);
                GlStateManager._activeTexture(33984);
                GlStateManager._bindTexture(this.bound);
                GlStateManager._activeTexture(this.active);
            }
        }
    }
}

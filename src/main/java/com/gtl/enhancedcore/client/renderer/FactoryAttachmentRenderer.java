package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.structure.AssemblyLineK1;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.DesulfurizerDs01;
import com.gtl.enhancedcore.common.structure.LargeCrackerLr01;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

/** Optional, opaque additions. No block mask, entity hitbox, recipe changes or far-shell network lease. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FactoryAttachmentRenderer {
    private static final String SMELTER = FactoryAttachmentMesh.SMELTER, ASSEMBLY = FactoryAttachmentMesh.ASSEMBLY,
            GAS = FactoryAttachmentMesh.GAS, DESULFURIZER = FactoryAttachmentMesh.DESULFURIZER,
            WOOD = FactoryAttachmentMesh.WOOD, CRACKER = FactoryAttachmentMesh.CRACKER;
    public static final int GAS_SLOT = FactoryAttachmentMesh.GAS_SLOT, DESULFURIZER_SLOT = FactoryAttachmentMesh.DESULFURIZER_SLOT,
            WOOD_SLOT = FactoryAttachmentMesh.WOOD_SLOT, CRACKER_SLOT = FactoryAttachmentMesh.CRACKER_SLOT;
    private static final MachineResidency.Asset<FactoryAttachmentMesh>[] ASSETS = assets();
    private static final Map<MultiblockControllerMachine, Motion> CLOCKS = new WeakHashMap<>();
    private static ShaderInstance smelterShader, assemblyShader, gasShader, desulfurizerShader, woodShader, crackerShader;
    private static int assemblyParts, desulfurizerParts, crackerParts;

    private FactoryAttachmentRenderer() {}

    @SuppressWarnings("unchecked")
    private static MachineResidency.Asset<FactoryAttachmentMesh>[] assets() {
        var all = (MachineResidency.Asset<FactoryAttachmentMesh>[]) new MachineResidency.Asset<?>[CRACKER_SLOT + 1];
        for (int i = 0; i < all.length; i++) {
            if (i == 3) continue;
            int count = i;
            String file = switch (i) {
                case 0 -> "formed/" + SMELTER;
                case GAS_SLOT -> "formed/" + GAS;
                case DESULFURIZER_SLOT -> DESULFURIZER;
                case WOOD_SLOT -> "formed/" + WOOD;
                case CRACKER_SLOT -> CRACKER;
                default -> ASSEMBLY;
            };
            var texture = GTLEnhancedcore.id("textures/" + file + ".png");
            all[i] = new MachineResidency.Asset<>(input -> new FactoryAttachmentMesh(input, count), next -> {},
                    1, MachineTexture.Spec.atlas(texture));
        }
        return all;
    }

    public static MachineResidency.Asset<?> smelterAsset() { return ASSETS[0]; }
    public static MachineResidency.Asset<?> gasAsset() { return ASSETS[GAS_SLOT]; }
    public static MachineResidency.Asset<?> desulfurizerAsset() { return ASSETS[DESULFURIZER_SLOT]; }
    public static MachineResidency.Asset<?> woodAsset() { return ASSETS[WOOD_SLOT]; }
    public static MachineResidency.Asset<?> crackerAsset() { return ASSETS[CRACKER_SLOT]; }

    @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
        smelterShader = assemblyShader = gasShader = desulfurizerShader = woodShader = crackerShader = null;
        CLOCKS.clear();
        if (!MachineOverrideConfig.current().replaceOriginalStructures()) return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(SMELTER),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                if (loaded.getUniform("Part") == null || loaded.getUniform("Load") == null
                        || loaded.getUniform("LightRGB") == null) return;
                smelterShader = loaded;
                ASSETS[0].enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.error("Loading ABS-M1 attachment shader", error);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(ASSEMBLY),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                assemblyParts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                if (assemblyParts < 0 || loaded.getUniform("EmissionGain") == null
                        || loaded.getUniform("AmbientRGB") == null) return;
                assemblyShader = loaded;
                for (int i = 4; i <= 16; i++) ASSETS[i].enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.error("Loading AL-K1 attachment shader", error);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(GAS),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                if (loaded.getUniform("Part") == null || loaded.getUniform("Load") == null) return;
                gasShader = loaded;
                ASSETS[GAS_SLOT].enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.error("Loading LGC-V1 attachment shader", error);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(DESULFURIZER),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                desulfurizerParts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                if (desulfurizerParts < 0 || loaded.getUniform("EmissionGain") == null) return;
                desulfurizerShader = loaded;
                ASSETS[DESULFURIZER_SLOT].enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.error("Loading DS-01 attachment shader", error);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(WOOD),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                if (loaded.getUniform("Part") == null || loaded.getUniform("Load") == null
                        || loaded.getUniform("LightRGB") == null) return;
                woodShader = loaded;
                ASSETS[WOOD_SLOT].enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.error("Loading WDT-1 attachment shader", error);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(CRACKER),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                crackerParts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                if (crackerParts < 0 || loaded.getUniform("EmissionGain") == null) return;
                crackerShader = loaded;
                ASSETS[CRACKER_SLOT].enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.error("Loading LR-01 r2 attachment shader", error);
        }
    }

    public record Layout(DraconicModel.Placement site, AABB bounds, int inputs) {}

    private static final net.minecraft.resources.ResourceLocation GAS_DATUM =
            new net.minecraft.resources.ResourceLocation("gtceu", "iv_hermetic_casing");
    private static final net.minecraft.resources.ResourceLocation GAS_PIPE =
            new net.minecraft.resources.ResourceLocation("gtceu", "tungstensteel_pipe_casing");
    private static final net.minecraft.resources.ResourceLocation GAS_GRATE =
            new net.minecraft.resources.ResourceLocation("gtceu", "assembly_line_grating");
    private static final Direction[] GAS_AXES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    
    // The native LGC-V1 match puts the unrotatable controller at pattern (6,3,3), not the authored
    // model datum at (6,1,7). GT may rotate the actual formed body while reporting NORTH.
    // Check the actual, compulsory datum + handed pipe/grate pair, not any optional hatch.
    private static DraconicModel.Placement gasSite(MultiblockControllerMachine machine) {
        var pattern = (BlockPatternAccessor) machine.getPattern();
        if (pattern == null) return null;
        var grid = pattern.gtlEnhancedcore$getBlockMatches();
        var c = pattern.enhanced$getCenterOffset();
        if (grid.length != 8 || grid[0].length != 9 || grid[0][0].length != 13 || c.length < 3
                || c[0] != 6 || !(c[1] == 3 && c[2] == 3 || c[1] == 1 && c[2] == 7)) return null;
        var level = machine.getLevel();
        if (c[1] == 3 && level != null) {
            var reg = net.minecraftforge.registries.ForgeRegistries.BLOCKS;
            var datum = reg.getValue(GAS_DATUM); var pipe = reg.getValue(GAS_PIPE); var grate = reg.getValue(GAS_GRATE);
            var control = machine.getPos();
            for (var front : GAS_AXES) {
                var anchor = control.relative(front, 4).below(2);
                if (!level.hasChunkAt(anchor) || !level.getBlockState(anchor).is(datum)) continue;
                var right = front.getCounterClockWise();
                var pipeAt = control.above().relative(right.getOpposite());
                var grateAt = control.above().relative(right);
                if (!level.hasChunkAt(pipeAt) || !level.hasChunkAt(grateAt) ||
                        !level.getBlockState(pipeAt).is(pipe) || !level.getBlockState(grateAt).is(grate)) continue;
                return new DraconicModel.Placement(anchor, BlockPos.ZERO.relative(right),
                        BlockPos.ZERO.above(), BlockPos.ZERO.relative(front.getOpposite()));
            }
            // Never materialize a misaligned attachment for a real client that has not loaded its witnesses yet.
            if (level instanceof ClientLevel) return null;
        }
        // A JEI staging/dummy world may not contain blocks. Use the canonical authored datum there.
        var base = DraconicModel.Placement.ofPatternOrigin(machine);
        var origin = BlockPos.of(base.pos(c[0]-6, 1-c[1], c[2]-7));
        return new DraconicModel.Placement(origin, base.x().multiply(-1), base.y(), base.z());
    }

    public static Layout layout(MultiblockControllerMachine machine, int inputs) {
        if (inputs < 0 || inputs > CRACKER_SLOT || inputs == 3) return null;
        final DraconicModel.Placement site;
        final Vector3f low, high;
        if (inputs == 0) {
            if (!FactoryPresentation.SMELTER.equals(machine.getDefinition().getId())
                    || !StructurePatterns.usesReplacement(machine.getDefinition())) return null;
            var base = DraconicModel.Placement.ofPatternOrigin(machine);
            // Unlike the orbital GLBs, the smelter SHM was authored +X toward LEFT
            // and uses an odd-handed north basis. Adjust winding only at draw.
            site = new DraconicModel.Placement(base.origin(), base.x().multiply(-1), base.y(), base.z());
            low = new Vector3f(-5.5f, -1.5f, -.5f);
            high = new Vector3f(5.5f, 6.5f, 5.72f);
        } else if (inputs == GAS_SLOT) {
            if (!FactoryPresentation.GAS.equals(machine.getDefinition().getId())
                    || !StructurePatterns.usesReplacement(machine.getDefinition())
                    || machine.getFrontFacing() != Direction.NORTH || machine.isFlipped()) return null;
            site = gasSite(machine);
            if (site == null) return null;
            low = new Vector3f(-6.5f, -1.5f, -.5f);
            high = new Vector3f(6.5f, 7.75f, 7.5f);
        } else if (inputs == DESULFURIZER_SLOT) {
            site = DesulfurizerDs01.placement(machine);
            if (site == null) return null;
            low = new Vector3f(-6.5f, -2.5f, -1.5f);
            high = new Vector3f(6.5f, 6.5f, 5.5f);
        } else if (inputs == WOOD_SLOT) {
            if (!FactoryPresentation.WOOD.equals(machine.getDefinition().getId())
                    || !StructurePatterns.usesReplacement(machine.getDefinition())) return null;
            var pattern = (BlockPatternAccessor) machine.getPattern();
            if (pattern == null) return null;
            var cells = pattern.gtlEnhancedcore$getBlockMatches();
            var center = pattern.enhanced$getCenterOffset();
            if (cells.length != 43 || cells[0].length != 42 || cells[0][0].length != 45
                    || center[0] != 22 || center[1] != 2 || center[2] != 40) return null;
            var base = DraconicModel.Placement.ofPatternOrigin(machine);
            site = new DraconicModel.Placement(base.origin(), base.x().multiply(-1), base.y(), base.z());
            low = new Vector3f(-22.5f, -2.5f, -2.5f);
            high = new Vector3f(22.5f, 39.5f, 40.5f);
        } else if (inputs == CRACKER_SLOT) {
            site = LargeCrackerLr01.placement(machine);
            if (site == null) return null;
            low = new Vector3f(-10.5f, -2.5f, -.5f);
            high = new Vector3f(10.5f, 7.5f, 8.5f);
        } else {
            if (!AssemblyLineK1.enabled(machine)) return null;
            site = AssemblyLineK1.placement(machine);
            low = new Vector3f(-4.5f, -1.5f, -.5f);
            high = new Vector3f(inputs + 4.5f, 7.5f, 6.5f);
        }
        var lo = new Vector3f(); var hi = new Vector3f();
        site.basis().transformAab(low, high, lo, hi);
        return new Layout(site, new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(site.center()), inputs);
    }

    static void world(RenderLevelStageEvent event, Matrix4f view, WorkableMultiblockMachine[] machines) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || !MachineOverrideConfig.current().replaceOriginalStructures()) return;
        var eye = event.getCamera().getPosition();
        var projection = event.getProjectionMatrix();
        float partial = mc.isPaused() ? 0 : Math.max(0, Math.min(Math.nextDown(1f), event.getPartialTick()));
        long tick = level.getGameTime();
        boolean effects = GalaxyEffectSettings.quality() > 0;
        float daylight = level.dimensionType().hasSkyLight() ? clamp(level.getSkyDarken(partial)) : 0;
        var sun = sun(level, partial);
        try (var pass = new GiantMachinePass()) {
            for (var machine : machines) {
                var data = FactoryPresentation.of(machine);
                if (data == null || !machine.isFormed() || machine.getHolder().self().isRemoved()
                        || IGTLRenderDisabled.isRenderDisabled(machine)) {
                    CLOCKS.remove(machine);
                    continue;
                }
                boolean assembly = AssemblyLineK1.ID.equals(machine.getDefinition().getId());
                var id = machine.getDefinition().getId();
                int inputs = assembly ? data.assemblyInputs() : FactoryPresentation.GAS.equals(id) ? GAS_SLOT
                        : DesulfurizerDs01.ID.equals(id) ? DESULFURIZER_SLOT : FactoryPresentation.WOOD.equals(id) ? WOOD_SLOT
                        : LargeCrackerLr01.ID.equals(id) ? CRACKER_SLOT : 0;
                var layout = assembly && inputs == 0 ? null : layout(machine, inputs);
                if (layout == null) {
                    CLOCKS.remove(machine);
                    continue;
                }
                if (!GiantMachinePass.visible(event, machine, layout.bounds())) continue;
                var asset = ASSETS[inputs];
                var model = asset.model();
                if (model == null) {
                    CLOCKS.remove(machine);
                    continue;
                }
                var state = CLOCKS.computeIfAbsent(machine, ignored -> new Motion());
                var site = layout.site();
                if (!site.equals(state.site) || state.inputs != inputs) state.relocate(site, inputs);
                if (state.needsProbe(tick)) {
                    state.clear = model.air.length == 0 || clear(level, site, model.air);
                    state.lighting = sample(level, site, inputs);
                    state.probe = tick;
                }
                long pulse = data.lastWorkTick();
                if (!state.clear) {
                    state.reset(pulse);
                    continue;
                }
                var logic = machine.getRecipeLogic();
                boolean working = logic != null && logic.isWorkingEnabled() && logic.isWorking() && !logic.isWaiting()
                        && fresh(pulse, tick, 7);
                var animation = state.frame(inputs, tick, partial, pulse, working, effects);
                var basis = site.basis();
                var center = site.center();
                var modelView = new Matrix4f();
                GiantMachinePass.worldFrame(modelView, view, eye, center.x, center.y, center.z, basis);
                var localEye = basis.transpose3x3(new Matrix4f())
                        .transformDirection(eye.subtract(center).toVector3f());
                draw(pass, asset, model, inputs, animation, modelView, basis, projection, localEye,
                        sun, state.lighting, daylight, view, false);
            }
        }
    }

    public static void preview(int inputs, Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        var asset = ASSETS[inputs];
        var model = asset.model();
        if (model == null) return;
        var effects = GalaxyEffectSettings.quality() > 0;
        var lighting = new Lights(1, 0);
        var previewView = RenderSystem.getModelViewMatrix();
        var eye = new Matrix4f(frame).invert().transformPosition(new Vector3f());
        try (var pass = new GiantMachinePass()) {
            float idle = !effects ? 0 : inputs == DESULFURIZER_SLOT ? .14f : inputs >= 4 && inputs <= 16 ? .115f : 0;
            draw(pass, asset, model, inputs, new Frame(0, idle, false),
                    frame, basis, projection, eye, new Vector3f(.45f, .83f, -.38f),
                    lighting, 1, previewView, true);
        }
    }

    private static void draw(GiantMachinePass pass, MachineResidency.Asset<FactoryAttachmentMesh> asset,
                             FactoryAttachmentMesh model, int inputs, Frame work, Matrix4f frame, Matrix4f basis,
                             Matrix4f projection, Vector3f localEye, Vector3f sun, Lights light, float daylight,
                             Matrix4f view, boolean preview) {
        boolean gas = inputs == GAS_SLOT;
        boolean ds = inputs == DESULFURIZER_SLOT;
        boolean wood = inputs == WOOD_SLOT;
        boolean cracker = inputs == CRACKER_SLOT;
        boolean assembly = inputs >= 4 && inputs <= 16 || ds || cracker;
        var shader = ds ? desulfurizerShader : gas ? gasShader : wood ? woodShader : cracker ? crackerShader
                : assembly ? assemblyShader : smelterShader;
        if (shader == null) return;
        pass.bind(shader, asset.texture(0), projection, 1);
        shader.setSampler("Sampler0", asset.texture(0));
        shader.safeGetUniform("ModelViewMat").set(frame);
        float sky = daylight * light.sky(), block = light.block();
        if (assembly) {
            var worldSun = view.transformDirection(sun, new Vector3f()).normalize();
            var worldUp = view.transformDirection(new Vector3f(0, 1, 0)).normalize();
            shader.safeGetUniform("SunVS").set(worldSun);
            shader.safeGetUniform("UpVS").set(worldUp);
            shader.safeGetUniform("AmbientRGB").set(Math.max(.058f + .622f * sky, .65f * block),
                    Math.max(.063f + .657f * sky, .51f * block), Math.max(.078f + .722f * sky, .37f * block));
            shader.safeGetUniform("DirectRGB").set(.96f * sky, .91f * sky, .82f * sky);
            shader.safeGetUniform("Exposure").set(1f);
            shader.safeGetUniform("EmissionGain").set(work.gain());
            shader.apply();
        } else {
            var inverse = basis.transpose3x3(new Matrix4f());
            shader.safeGetUniform("EyeLocal").set(localEye);
            shader.safeGetUniform("KeyLocal").set(inverse.transformDirection(sun, new Vector3f()));
            shader.safeGetUniform("UpLocal").set(inverse.transformDirection(new Vector3f(0, 1, 0)));
            shader.safeGetUniform("LightRGB").set(Math.max(.09f + .91f * sky, .99f * block),
                    Math.max(.10f + .90f * sky, .83f * block), Math.max(.12f + .88f * sky, .65f * block));
            shader.safeGetUniform("Phase").set(work.sample() / (gas ? 120.0f : wood ? 144.0f : 96.0f));
            shader.safeGetUniform("Load").set(work.gain());
            shader.safeGetUniform("Emission").set(preview ? 0f : 1f);
        }
        int front = GL11.glGetInteger(GL11.GL_FRONT_FACE);
        try {
            RenderSystem.enableCull();
            GL11.glFrontFace(basis.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
            model.draw(shader, ds ? desulfurizerParts : cracker ? crackerParts : assemblyParts,
                    work.sample(), work.gain(), work.workOnly());
            if (wood || gas && work.workOnly()) {
                int equationRGB = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
                int equationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
                try {
                    model.bindOverlay(shader);
                    RenderSystem.disableCull();
                    RenderSystem.depthMask(false);
                    RenderSystem.enableBlend();
                    GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
                    RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                            GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    model.drawOverlay();
                } finally {
                    GL20.glBlendEquationSeparate(equationRGB, equationAlpha);
                    RenderSystem.disableBlend();
                    RenderSystem.depthMask(true);
                }
            }
        } finally {
            GL11.glFrontFace(front);
            RenderSystem.disableCull();
        }
    }

    private record Frame(float sample, float gain, boolean workOnly) {}
    private record Lights(float sky, float block) {}

    private static float clamp(float value) { return Math.max(0, Math.min(1, value)); }
    private static boolean fresh(long pulse, long tick, long tolerance) {
        return pulse != FactoryPresentation.NO_PULSE && pulse <= tick + 6 && pulse >= tick - tolerance;
    }

    private static final class Motion {
        DraconicModel.Placement site;
        int inputs;
        long probe = Long.MIN_VALUE, lastPulse = FactoryPresentation.NO_PULSE;
        Lights lighting = new Lights(0, 0);
        boolean clear, rolling;
        double time = Double.NaN, hold = Double.NEGATIVE_INFINITY, gain, phase;

        boolean needsProbe(long tick) { return probe == Long.MIN_VALUE || tick < probe || tick - probe >= 5; }

        void relocate(DraconicModel.Placement next, int count) {
            site = next; inputs = count; probe = Long.MIN_VALUE;
            reset(FactoryPresentation.NO_PULSE);
        }

        void reset(long pulse) {
            time = Double.NaN;
            hold = Double.NEGATIVE_INFINITY;
            gain = phase = 0;
            rolling = false;
            lastPulse = pulse;
        }

        Frame frame(int inputs, long tick, float partial, long pulse, boolean working, boolean fx) {
            double now = tick + (double) partial;
            if (!fx) {
                if (inputs == GAS_SLOT) {
                    gain = 0;
                    hold = Double.NEGATIVE_INFINITY;
                    time = now;
                    lastPulse = pulse;
                    return new Frame(Math.min((float) (phase * 1.2), Math.nextDown(120f)), 0, false);
                }
                reset(pulse);
                return new Frame(0, 0, false);
            }
            if (Double.isFinite(time) && now < time - 1) reset(pulse);
            double elapsed = Double.isNaN(time) ? 0 : Math.max(0, now - time);
            time = Double.isNaN(time) ? now : Math.max(now, time);
            boolean start = pulse != lastPulse && fresh(pulse, tick, 12);
            lastPulse = pulse;
            if (inputs == 0) {
                if (start && now > hold && gain == 0) elapsed = Math.min(1, elapsed);
                if (working || start) hold = now + 12;
                gain = now <= hold ? Math.min(1, gain + elapsed / 6) : Math.max(0, gain - elapsed / 9);
                float sample = (Math.floorMod(tick, 80L) + partial) * 1.2f;
                return new Frame(sample, (float) gain, gain > .18);
            }
            if (inputs == GAS_SLOT) {
                if (start && now > hold && gain == 0) elapsed = Math.min(1, elapsed);
                if (working || start) hold = now + 14;
                double before = gain;
                gain = now <= hold ? Math.min(1, gain + elapsed / 10) : Math.max(0, gain - elapsed / 14);
                phase = (phase + (before + gain) * .5 * elapsed) % 100.0;
                return new Frame(Math.min((float) (phase * 1.2), Math.nextDown(120f)), (float) gain, gain > .14);
            }
            if (inputs == WOOD_SLOT) {
                if (start && now > hold && gain == 0) elapsed = Math.min(1, elapsed);
                if (working || start) hold = now + 18;
                double before = gain;
                gain = now <= hold ? Math.min(1, gain + elapsed / 12) : Math.max(0, gain - elapsed / 16);
                phase = (phase + (before + gain) * .5 * elapsed) % 110.0;
                return new Frame(Math.min((float) (phase * 144. / 110.), Math.nextDown(144f)), (float) gain, gain > .12);
            }
            if (!rolling && (working || start)) {
                rolling = true;
                phase = 0;
                elapsed = 0;
            }
            if (rolling) {
                phase += elapsed * (working ? 1 : 4);
                if (working) phase %= 100;
                else if (phase >= 100) {
                    rolling = false;
                    phase = 0;
                }
            }
            return rolling ? new Frame(Math.min((float) (phase * 1.2), Math.nextDown(120f)), 1, true)
                    : new Frame(0, inputs == DESULFURIZER_SLOT ? .14f : inputs == CRACKER_SLOT ? 0f : .115f, false);
        }
    }

    private static Vector3f sun(ClientLevel level, float partial) {
        float angle = level.getTimeOfDay(partial) * (float) (Math.PI * 2);
        return new Vector3f(-(float) Math.sin(angle), (float) Math.cos(angle), -.29f).normalize();
    }

    private static Lights sample(ClientLevel level, DraconicModel.Placement site, int inputs) {
        int[][] probes = switch (inputs) {
            case 0 -> new int[][]{{0, 3, -1}, {-3, 4, 1}, {3, 4, 1}, {0, 8, 3}, {0, 3, 6}};
            case GAS_SLOT -> new int[][]{{-3, 3, 1}, {3, 4, 1}, {6, 4, 2}, {1, 8, 3}, {0, 3, 8}};
            case DESULFURIZER_SLOT -> new int[][]{{0, 3, -2}, {-4, 4, 2}, {4, 4, 2}, {0, 7, 3}, {0, 4, 6}};
            case WOOD_SLOT -> new int[][]{{0, 3, -1}, {-12, 7, 6}, {12, 17, 19}, {0, 24, 20}, {0, 19, 28}};
            case CRACKER_SLOT -> new int[][]{{0, 3, -1}, {-7, 4, 4}, {7, 4, 4}, {0, 6, 5}, {0, 3, 9}};
            default -> new int[][]{{0, 3, -1}, {inputs / 2, 3, 2}, {inputs, 3, 5}, {inputs / 2, 8, 2}};
        };
        int sky = 0, block = 0, count = 0;
        for (var p : probes) {
            var pos = BlockPos.of(site.pos(p[0], p[1], p[2]));
            if (!level.hasChunkAt(pos)) continue;
            // Keep natural sky and local emission separate before applying the time of day.
            sky += level.getBrightness(LightLayer.SKY, pos);
            block += level.getBrightness(LightLayer.BLOCK, pos);
            count++;
        }
        return count == 0 ? new Lights(0, 0) : new Lights(sky / (15f * count), block / (15f * count));
    }

    static boolean clear(ClientLevel level, DraconicModel.Placement site, BlockPos[] air) {
        var boxes = new AABB[air.length];
        var candidates = new HashSet<BlockPos>();
        for (int i = 0; i < air.length; i++) {
            var a = air[i];
            var world = BlockPos.of(site.pos(a.getX(), a.getY(), a.getZ()));
            if (!level.hasChunkAt(world) || !level.getBlockState(world).isAir()) return false;
            boxes[i] = new AABB(world);
            for (var around : BlockPos.betweenClosed(world.offset(-1, -1, -1), world.offset(1, 1, 1))) {
                candidates.add(around.immutable());
            }
        }
        for (var around : candidates) {
            if (!level.hasChunkAt(around)) return false;
            var state = level.getBlockState(around);
            if (state.isAir()) continue;
            var collision = state.getCollisionShape(level, around);
            if (collision.isEmpty()) continue;
            var b = collision.bounds();
            if (b.minX >= 0 && b.minY >= 0 && b.minZ >= 0 && b.maxX <= 1 && b.maxY <= 1 && b.maxZ <= 1) continue;
            var shape = b.move(around);
            for (var need : boxes) if (shape.intersects(need)) return false;
        }
        return true;
    }
}

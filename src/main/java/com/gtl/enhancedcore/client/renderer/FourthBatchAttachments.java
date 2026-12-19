package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.FourthBatchPatterns;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

/** Depth-tested optional hardware. No vanilla mask, added hitboxes, shell messages, or recipe control. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FourthBatchAttachments {
    public static final List<ResourceLocation> IDS = List.of(FourthBatchPatterns.MABS,
            FourthBatchPatterns.MBF, FourthBatchPatterns.NCF);
    private static final Map<ResourceLocation, Kind> KINDS = Map.of(
            FourthBatchPatterns.MABS, Kind.ALLOY, FourthBatchPatterns.MBF, Kind.BLAST,
            FourthBatchPatterns.NCF, Kind.NEUTRON);
    private static final Map<WorkableMultiblockMachine, Motion> CLOCKS = new WeakHashMap<>();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);

    private FourthBatchAttachments() {}

    private enum Kind {
        ALLOY(FourthBatchMeshes.ALLOY, FourthBatchMeshes::alloy, 23, 19, 23, 11, 2, 19,
                new AABB(-11.5, -2.5, -19.5, 11.5, 16.5, 3.5),
                new int[][]{{0,3,3},{0,11,-18},{-12,7,-8},{12,7,-8},{0,17,-10}},
                20, 120, 9,
                "EyeLocal", "UpLocal", "KeyLocal", "LightRGB", "Phase", "Turns", "Load", "Emission"),
        BLAST(FourthBatchMeshes.BLAST, FourthBatchMeshes::blast, 43, 34, 39, 21, 2, 37,
                new AABB(-21.5, -2.5, -37.5, 21.5, 31.5, 1.5),
                new int[][]{{0,11,5},{0,11,31},{-14,12,18},{14,12,18},{0,33,18}},
                12, 160, 5,
                "NormalToWorld", "Exposure", "Daylight", "SiteSky", "SiteBlock", "Frame", "Pass", "State"),
        NEUTRON(FourthBatchMeshes.NEUTRON, FourthBatchMeshes::neutron, 23, 21, 21, 11, 1, 20,
                new AABB(-11.5, -1.5, -.5, 11.5, 20.5, 20.5),
                new int[][]{{0,9,-1},{0,9,21},{-12,10,10},{12,10,10},{0,20,11}},
                10, 120, 6,
                "SunVS", "UpVS", "AmbientRGB", "DirectRGB", "Exposure", "WorkTime", "EmissionGain");

        final String name;
        final int width, height, depth, x, y, z, hold, period, rise;
        final AABB local;
        final int[][] lights;
        final String[] uniforms;
        final MachineResidency.Asset<FourthBatchMeshes.Model> asset;
        ShaderInstance shader;
        int parts;

        Kind(String name, MachineResidency.Loader<FourthBatchMeshes.Model> loader, int width, int height,
             int depth, int x, int y, int z, AABB local, int[][] lights, int hold, int period, int rise, String... uniforms) {
            this.name = name;
            this.width = width; this.height = height; this.depth = depth;
            this.x = x; this.y = y; this.z = z;
            this.local = local; this.lights = lights;
            this.hold = hold; this.period = period; this.rise = rise;
            this.uniforms = uniforms;
            boolean field = FourthBatchMeshes.BLAST.equals(name);
            var color = GTLEnhancedcore.id("textures/" + (field ? "" : "formed/") + name + ".png");
            var texture = field ? blastAtlas(color) : MachineTexture.Spec.atlas(color);
            asset = field ? new MachineResidency.Asset<>(loader, ignored -> {}, 2, texture,
                    blastAtlas(GTLEnhancedcore.id("textures/" + name + "_field.png")))
                    : new MachineResidency.Asset<>(loader, ignored -> {}, 1, texture);
        }

        private static MachineTexture.Spec blastAtlas(ResourceLocation location) {
            // Match the reviewed GLSL pass: linear/trilinear RGBA8, 7 downsampled levels, clamped.
            return new MachineTexture.Spec(location, 0, 0, GL11.GL_RGBA8, 7, true);
        }

        Site site(MultiblockControllerMachine m) {
            if (!FourthBatchPatterns.matches(m, width, height, depth, x, y, z)) return null;
            var base = DraconicModel.Placement.ofPatternOrigin(m);
            var pattern = new DraconicModel.Placement(base.origin(), base.x().multiply(-1), base.y(), base.z().multiply(-1));
            // MABS uses pattern-space positions and probes. MBF stores D-baked vertices but P-space
            // probes. SQ1 stores canonical north/world vertices; its pattern is X symmetric.
            var art = this == NEUTRON ? base : pattern;
            var probe = this == ALLOY ? pattern : base;
            var lo = new Vector3f();
            var hi = new Vector3f();
            art.basis().transformAab(new Vector3f((float)local.minX, (float)local.minY, (float)local.minZ),
                    new Vector3f((float)local.maxX, (float)local.maxY, (float)local.maxZ), lo, hi);
            return new Site(art, probe, new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(art.center()));
        }
    }

    private record Site(DraconicModel.Placement art, DraconicModel.Placement probe, AABB bounds) {}
    public record Layout(Vec3 center, Matrix4f basis, AABB bounds) {}

    public static MachineResidency.Asset<?> previewAsset(ResourceLocation id) { return KINDS.get(id).asset; }

    public static Layout layout(MultiblockControllerMachine machine) {
        var kind = KINDS.get(machine.getDefinition().getId());
        var site = kind == null ? null : kind.site(machine);
        return site == null ? null : new Layout(site.art.center(), site.art.basis(), site.bounds);
    }

    @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
        CLOCKS.clear();
        world.clear();
        for (var kind : Kind.values()) { kind.shader = null; kind.parts = -1; }
        if (!MachineOverrideConfig.current().replaceOriginalStructures()) return;
        for (var kind : Kind.values()) {
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(kind.name),
                        DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), shader -> {
                    if (shader.getUniform("ModelViewMat") == null || shader.getUniform("ProjMat") == null) return;
                    for (var name : kind.uniforms) if (shader.getUniform(name) == null) return;
                    int parts = kind == Kind.ALLOY ? -1 : GL20.glGetUniformLocation(shader.getId(), "Parts[0]");
                    if (kind != Kind.ALLOY && parts < 0) return;
                    kind.parts = parts;
                    kind.shader = shader;
                    kind.asset.enable();
                });
            } catch (IOException | RuntimeException ex) {
                GTLEnhancedcore.LOGGER.warn("Fourth batch shader unavailable, showing only the native blocks: " + kind.name, ex);
            }
        }
    }

    static void world(RenderLevelStageEvent event, Matrix4f view, WorkableMultiblockMachine[] machines) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (world.get() != level) {
            CLOCKS.clear();
            world = new WeakReference<>(level);
        }
        if (level == null || MachineShaders.shadow()) return;
        float partial = mc.isPaused() ? 0 : clampPartial(event.getPartialTick());
        long tick = level.getGameTime();
        var eye = event.getCamera().getPosition();
        float daylight = level.dimensionType().hasSkyLight() ? clamp(level.getSkyDarken(partial)) : 0;
        float angle = level.getTimeOfDay(partial) * (float) (Math.PI * 2);
        var sun = new Vector3f(-(float) Math.sin(angle), (float) Math.cos(angle), -.29f).normalize();
        boolean fx = GalaxyEffectSettings.quality() > 0;
        var frame = new Matrix4f();
        try (var pass = new GiantMachinePass()) {
            for (var m : machines) {
                var kind = KINDS.get(m.getDefinition().getId());
                if (kind == null) continue;
                var effects = FactoryPresentation.of(m);
                if (kind.shader == null || effects == null || m.getLevel() != level || !m.isFormed()
                        || m.getHolder().self().isRemoved() || IGTLRenderDisabled.isRenderDisabled(m)) {
                    CLOCKS.remove(m); continue;
                }
                var site = kind.site(m);
                if (site == null) { CLOCKS.remove(m); continue; }
                if (!MachineView.visible(event, site.bounds)) continue;
                var model = kind.asset.model();
                if (model == null) { CLOCKS.remove(m); continue; }
                var motion = CLOCKS.get(m);
                if (motion == null || motion.model != model || motion.formation != effects.fourthBatchFormation()
                        || !site.equals(motion.site)) {
                    motion = new Motion(site, model, effects.fourthBatchFormation());
                    CLOCKS.put(m, motion);
                }
                motion.probe(level, kind, tick);
                if (!motion.clear) { motion.clock.reset(); continue; }
                boolean paid = FactoryPresentation.fourthBatchWorking(m, tick, kind.hold);
                var work = motion.clock.next(kind, tick, partial, paid, fx);
                var basis = site.art.basis();
                GiantMachinePass.worldFrame(frame, view, eye, site.art.origin(), basis);
                draw(pass, kind, model, frame, basis, event.getProjectionMatrix(), view, sun,
                        motion.sky, motion.block, daylight, work);
            }
        }
    }

    public static void preview(ResourceLocation id, Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        var kind = KINDS.get(id);
        if (kind == null || kind.shader == null) return;
        var model = kind.asset.model();
        if (model == null) return;
        try (var pass = new GiantMachinePass()) {
            draw(pass, kind, model, frame, basis, projection, RenderSystem.getModelViewMatrix(),
                    new Vector3f(.42f, .83f, -.38f).normalize(), new float[]{1,1,1,1,1}, new float[5],
                    1, new Frame(0, 0, false, GalaxyEffectSettings.quality() > 0));
        }
    }

    private static void draw(GiantMachinePass pass, Kind kind, FourthBatchMeshes.Model model, Matrix4f frame,
                             Matrix4f basis, Matrix4f projection, Matrix4f view, Vector3f sun,
                             float[] sky, float[] block, float day, Frame work) {
        var shader = kind.shader;
        pass.bind(shader, kind.asset.texture(0), projection, 1f);
        shader.safeGetUniform("ModelViewMat").set(frame);
        int front = GL11.glGetInteger(GL11.GL_FRONT_FACE);
        try {
            RenderSystem.enableCull();
            GL11.glFrontFace(basis.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
            if (model instanceof FourthBatchMeshes.Alloy alloy) {
                var inv = basis.transpose3x3(new Matrix4f());
                shader.safeGetUniform("EyeLocal").set(new Matrix4f(frame).invert().transformPosition(new Vector3f()));
                shader.safeGetUniform("KeyLocal").set(inv.transformDirection(sun, new Vector3f()));
                shader.safeGetUniform("UpLocal").set(inv.transformDirection(0, 1, 0, new Vector3f()));
                float a = mean(sky) * day, b = mean(block);
                shader.safeGetUniform("LightRGB").set(Math.max(.09f + .91f*a, .99f*b),
                        Math.max(.10f + .90f*a, .83f*b), Math.max(.12f + .88f*a, .65f*b));
                shader.safeGetUniform("Phase").set(work.phase);
                shader.safeGetUniform("Load").set(work.hot ? work.gain : 0f);
                shader.safeGetUniform("Emission").set(work.fx ? 1f : 0f);
                shader.safeGetUniform("Turns").set(0f); // Both MABS-01 draw groups are rigid.
                shader.apply();
                alloy.mesh()[0].draw();
                if (work.hot && work.gain > .025f) alloy.mesh()[1].draw();
            } else if (model instanceof FourthBatchMeshes.Blast blast) {
                drawBlast(kind, shader, blast, frame, basis, projection, sky, block, day, work);
            } else if (model instanceof FourthBatchMeshes.Neutron neutron) {
                var up = view.transformDirection(new Vector3f(0, 1, 0)).normalize();
                var key = view.transformDirection(sun, new Vector3f()).normalize();
                shader.safeGetUniform("SunVS").set(key);
                shader.safeGetUniform("UpVS").set(up);
                float a = mean(sky) * day, b = mean(block);
                shader.safeGetUniform("AmbientRGB").set(Math.max(.058f + .622f*a, .65f*b),
                        Math.max(.063f + .657f*a, .51f*b), Math.max(.078f + .722f*a, .37f*b));
                shader.safeGetUniform("DirectRGB").set(.96f*a, .91f*a, .82f*a);
                shader.safeGetUniform("EmissionGain").set(work.hot ? 1f : 0f);
                shader.safeGetUniform("WorkTime").set(work.hot ? work.gain : 0f, work.phase);
                shader.apply();
                neutron.draw(kind.parts, work.phase, work.hot);
            }
        } finally {
            GL11.glFrontFace(front);
            RenderSystem.disableCull();
        }
    }

    private static void drawBlast(Kind kind, ShaderInstance shader, FourthBatchMeshes.Blast blast, Matrix4f frame,
                                  Matrix4f basis, Matrix4f projection, float[] sky, float[] block, float day, Frame work) {
        int mode = work.hot ? 1 : 0;
        float sample = Math.min(work.phase * 192f, Math.nextDown(192f));
        if ((blast.mesh().prepare(frame, projection, mode, sample, work.gain) & 1) == 0) return;
        int active = GlStateManager._getActiveTexture();
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            shader.setSampler("Sampler1", kind.asset.texture(1));
            shader.safeGetUniform("NormalToWorld").set(new Matrix3f(basis));
            shader.safeGetUniform("Daylight").set(day);
            shader.safeGetUniform("SiteSky").set(sky[0], sky[1], (sky[2] + sky[3]) * .5f, sky[4]);
            shader.safeGetUniform("SiteBlock").set(block[0], block[1], (block[2] + block[3]) * .5f, block[4]);
            shader.safeGetUniform("Frame").set(sample);
            shader.safeGetUniform("Pass").set(0f);
            shader.safeGetUniform("State").set(work.fx ? (float) mode : -1f);
            shader.apply();
            blast.mesh().draw(kind.parts, 0);
        } finally {
            shader.clear();
            shader.setSampler("Sampler1", null);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(texture);
            GlStateManager._activeTexture(active);
        }
    }

    private static final class Motion {
        final Site site;
        final FourthBatchMeshes.Model model;
        final int formation;
        final BlockPos[] cells;
        final float[] sky = new float[5], block = new float[5];
        final Clock clock = new Clock();
        long tick = Long.MIN_VALUE, neighbours = Long.MIN_VALUE;
        boolean clear, exact;

        Motion(Site site, FourthBatchMeshes.Model model, int formation) {
            this.site = site; this.model = model; this.formation = formation;
            var offsets = model.air();
            cells = new BlockPos[offsets.length];
            for (int i = 0; i < offsets.length; i++) cells[i] = convert(site.probe, offsets[i]);
        }

        void probe(ClientLevel level, Kind kind, long now) {
            if (now == tick) return;
            tick = now;
            for (var pos : cells) if (!level.hasChunkAt(pos) || !level.getBlockState(pos).isAir()) {
                exact = clear = false;
                return;
            }
            if (!exact || neighbours == Long.MIN_VALUE || now < neighbours || now - neighbours >= 5) {
                clear = FactoryAttachmentRenderer.clear(level, site.probe, model.air());
                neighbours = now;
            }
            exact = true;
            if (!clear) return;
            for (int i = 0; i < sky.length; i++) {
                var a = kind.lights[i];
                var pos = BlockPos.of(site.probe.pos(a[0], a[1], a[2]));
                boolean loaded = level.hasChunkAt(pos);
                sky[i] = loaded ? level.getBrightness(LightLayer.SKY, pos) / 15f : 0;
                block[i] = loaded ? level.getBrightness(LightLayer.BLOCK, pos) / 15f : 0;
            }
        }

        private static BlockPos convert(DraconicModel.Placement p, BlockPos b) {
            return BlockPos.of(p.pos(b.getX(), b.getY(), b.getZ()));
        }
    }

    private record Frame(float phase, float gain, boolean hot, boolean fx) {}

    private static final class Clock {
        double last = Double.NaN, phase, gain;
        void reset() { last = Double.NaN; phase = gain = 0; }

        Frame next(Kind kind, long tick, float partial, boolean paid, boolean fx) {
            if (!fx) { reset(); return new Frame(0, 0, false, false); }
            double now = tick + (double) partial;
            if (!Double.isFinite(last) || now < last - 1.0 || now - last > 40) {
                reset();
                last = now - 1;
            }
            double dt = Math.max(0, now - last);
            last = Math.max(last, now);
            if (paid) {
                gain = Math.min(1, gain + dt / kind.rise);
                phase = (phase + dt / kind.period) % 1.0;
            } else if (kind == Kind.BLAST) {
                // Geometry can settle while the work-only meshes and heat switch off immediately.
                gain = Math.max(0, gain - dt / 18.0);
                if (gain == 0) phase = 0;
            } else {
                // Mechanical pose holds; no false light during waiting, disable, or a stale pulse.
                gain = 0;
            }
            return new Frame(Math.min((float) phase, Math.nextDown(1f)), (float) gain, paid && gain > .025, true);
        }
    }

    private static float mean(float[] x) { return (x[0] + x[1] + x[2] + x[3] + x[4]) * .2f; }
    private static float clamp(float value) { return Math.max(0, Math.min(1, value)); }
    private static float clampPartial(float value) { return Math.max(0, Math.min(Math.nextDown(1f), value)); }
}

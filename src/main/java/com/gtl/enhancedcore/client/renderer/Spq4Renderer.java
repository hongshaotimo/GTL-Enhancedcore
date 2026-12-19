package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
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
import org.lwjgl.opengl.GL30;

/** Optional Q4 equipment and normal-alpha fields; no world light, masking or additional collision. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class Spq4Renderer {
    private static final RelativeDirection[] AXES = {RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT};
    private static final int[][] LIGHT = {{-29,22,-67},{35,22,-67},{3,26,-69},{3,16,-34},{3,16,-107},{3,23,-69}};
    private static final Map<WorkableMultiblockMachine, Motion> MOTIONS = new WeakHashMap<>();
    private static WeakReference<ClientLevel> levelRef = new WeakReference<>(null);
    private static ShaderInstance program;
    private static int parts = -1;
    private static final long NONE = Spq4Presentation.NONE;
    private static final MachineResidency.Asset<Spq4Mesh> ASSET = new MachineResidency.Asset<>(Spq4Mesh::new,
            ignored -> {}, 1, MachineTexture.Spec.atlas(GTLEnhancedcore.id(Spq4Mesh.ATLAS)));

    private Spq4Renderer() {}
    public static MachineResidency.Asset<?> previewAsset() { return ASSET; }

    @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
        program = null;
        parts = -1;
        MOTIONS.clear();
        levelRef.clear();
        if (!Spq4Presentation.enabled()) return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(Spq4Mesh.NAME),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), shader -> {
                int uniform = GL20.glGetUniformLocation(shader.getId(), "Parts[0]");
                if (uniform < 0) return;
                for (var n : new String[]{"ModelViewMat", "ProjMat", "SunVS", "UpVS", "AmbientRGB",
                        "DirectRGB", "EmissionGain", "Phase", "Load"})
                    if (shader.getUniform(n) == null) return;
                parts = uniform;
                program = shader;
                ASSET.enable();
            });
        } catch (IOException | RuntimeException ex) {
            GTLEnhancedcore.LOGGER.warn("SP-Q4-R1 shader unavailable; leaving the block structure intact", ex);
        }
    }

    public record Layout(Vec3 center, Matrix4f basis, AABB bounds) {}

    private static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        if (!Spq4Presentation.selected(machine)) return null;
        var pattern = machine.getPattern();
        if (pattern == null || !Arrays.equals(pattern.structureDir, AXES)) return null;
        var access = (BlockPatternAccessor) pattern;
        var c = access.enhanced$getCenterOffset();
        var g = access.gtlEnhancedcore$getBlockMatches();
        if (g.length != Spq4Presentation.D || g[0].length != Spq4Presentation.H || g[0][0].length != Spq4Presentation.W
                || c[0] != Spq4Presentation.X || c[1] != Spq4Presentation.Y || c[2] != Spq4Presentation.Z
                || !g[c[2]][c[1]][c[0]].isController) return null;
        var f = machine.getFrontFacing();
        var u = machine.getUpwardsFacing();
        var flip = machine.isFlipped();
        return new DraconicModel.Placement(machine.getPos(), access.enhanced$chamberOffset(1,0,0,f,u,flip),
                access.enhanced$chamberOffset(0,1,0,f,u,flip), access.enhanced$chamberOffset(0,0,1,f,u,flip));
    }

    private static AABB bounds(DraconicModel.Placement p, Vector3f lo, Vector3f hi) {
        var a = new Vector3f();
        var b = new Vector3f();
        p.basis().transformAab(lo, hi, a, b);
        return new AABB(a.x, a.y, a.z, b.x, b.y, b.z).move(p.center());
    }

    public static Layout layout(MultiblockControllerMachine machine) {
        var p = placement(machine);
        return p == null ? null : new Layout(p.center(), p.basis(),
                bounds(p, new Vector3f(-62.5f,-27.5f,-138.5f), new Vector3f(68.5f,27.5f,.5f)));
    }

    static void world(RenderLevelStageEvent event, Matrix4f view, WorkableMultiblockMachine[] machines) {
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (levelRef.get() != level) { MOTIONS.clear(); levelRef = new WeakReference<>(level); }
        if (level == null || program == null || machines.length == 0) return;
        boolean any = false;
        for (var m : machines) if (Spq4Presentation.target(m.getDefinition().getId()) && m.isFormed()) { any = true; break; }
        if (!any) return;
        if (!depthPresent()) { MOTIONS.clear(); return; }
        var eye = event.getCamera().getPosition();
        var proj = event.getProjectionMatrix();
        long tick = level.getGameTime();
        float partial = mc.isPaused() ? 0f : Math.max(0f, Math.min(Math.nextDown(1f), event.getPartialTick()));
        boolean fx = GalaxyEffectSettings.quality() > 0;
        float daylight = level.dimensionType().hasSkyLight() ? Math.max(0f, Math.min(1f, level.getSkyDarken(partial))) : 0;
        float a = level.getTimeOfDay(partial) * (float) (Math.PI * 2);
        var sun = view.transformDirection(new Vector3f(-(float)Math.sin(a), (float)Math.cos(a), -.33f)).normalize();
        var up = view.transformDirection(new Vector3f(0,1,0)).normalize();
        var ordered = new ArrayList<Draw>();
        for (var machine : machines) {
            if (!Spq4Presentation.target(machine.getDefinition().getId())) continue;
            var pulse = Spq4Presentation.of(machine);
            if (pulse == null || !machine.isFormed() || machine.getLevel() != level
                    || machine.getHolder().self().isRemoved() || IGTLRenderDisabled.isRenderDisabled(machine)) {
                MOTIONS.remove(machine); continue;
            }
            var site = placement(machine);
            if (site == null) { MOTIONS.remove(machine); continue; }
            var envelope = bounds(site, new Vector3f(-28f,9f,-107f), new Vector3f(34f,26f,-31f));
            if (!MachineView.visible(event, envelope)) continue;
            var mesh = ASSET.model();
            if (mesh == null) { MOTIONS.remove(machine); continue; }
            var motion = MOTIONS.get(machine);
            if (motion == null || motion.epoch != pulse.formation() || !motion.site.equals(site) || motion.mesh != mesh) {
                motion = new Motion(site, pulse.formation(), mesh);
                MOTIONS.put(machine, motion);
            }
            if (!motion.clear(level, tick)) { motion.clock.cut(pulse.paid()); continue; }
            var logic = machine.getRecipeLogic();
            boolean allow = fx && logic != null && logic.isWorkingEnabled() && !logic.isWaiting();
            var frame = motion.clock.sample(tick, partial, pulse.start(), pulse.paid(), allow);
            float sky = daylight * motion.sky, block = motion.block;
            ordered.add(new Draw(mesh, site.basis(), site.origin(), frame, sky, block, envelope.getCenter().distanceToSqr(eye)));
        }
        if (ordered.isEmpty()) return;
        var transform = new Matrix4f();
        try (var pass = new GiantMachinePass()) {
            pass.bind(program, ASSET.texture(0), proj, 1);
            for (var d : ordered) {
                GiantMachinePass.worldFrame(transform, view, eye, d.origin, d.basis);
                uniforms(transform, sun, up, d.sky, d.block, d.frame, fx);
                opaque(d.mesh, d.basis, d.frame.phase);
            }
            // All opaque Q4 hardware writes depth before any Q4 field. Native glass remains in its own pass.
            ordered.sort(Comparator.comparingDouble(Draw::distance).reversed());
            for (var d : ordered) {
                if (d.frame.load <= 0f) continue;
                GiantMachinePass.worldFrame(transform, view, eye, d.origin, d.basis);
                uniforms(transform, sun, up, d.sky, d.block, d.frame, fx);
                field(d.mesh, d.frame.phase);
            }
        }
    }

    private static boolean depthPresent() {
        if (GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == 0)
            return GL11.glGetInteger(GL11.GL_DEPTH_BITS) > 0;
        return GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_NONE;
    }

    private record Draw(Spq4Mesh mesh, Matrix4f basis, BlockPos origin, Frame frame, float sky,
                        float block, double distance) {}

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (program == null) return;
        var mesh = ASSET.model();
        if (mesh == null) return;
        var view = RenderSystem.getModelViewMatrix();
        try (var pass = new GiantMachinePass()) {
            pass.bind(program, ASSET.texture(0), projection, 1);
            uniforms(frame, view.transformDirection(new Vector3f(.38f,.79f,-.52f)).normalize(),
                    view.transformDirection(new Vector3f(0,1,0)).normalize(), 1, 0, Frame.COLD,
                    GalaxyEffectSettings.quality() > 0);
            opaque(mesh, basis, 0f);
        }
    }

    private static void uniforms(Matrix4f frame, Vector3f sun, Vector3f up, float sky, float block,
                                 Frame motion, boolean fx) {
        program.safeGetUniform("ModelViewMat").set(frame);
        program.safeGetUniform("SunVS").set(sun);
        program.safeGetUniform("UpVS").set(up);
        program.safeGetUniform("AmbientRGB").set(Math.max(.058f + .562f*sky, .70f*block),
                Math.max(.064f + .616f*sky, .56f*block), Math.max(.084f + .666f*sky, .41f*block));
        program.safeGetUniform("DirectRGB").set(.97f*sky, .91f*sky, .86f*sky);
        program.safeGetUniform("EmissionGain").set(fx ? 1f : 0f);
        program.safeGetUniform("Phase").set(motion.phase);
        program.safeGetUniform("Load").set(motion.load);
    }

    private static void opaque(Spq4Mesh mesh, Matrix4f basis, float phase) {
        int front = GL11.glGetInteger(GL11.GL_FRONT_FACE);
        program.apply();
        try {
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            GL11.glFrontFace(basis.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
            for (int i = 0; i < 3; i++) mesh.drawGroup(i, parts, phase);
        } finally {
            GL11.glFrontFace(front);
            RenderSystem.disableCull();
        }
    }

    private static void field(Spq4Mesh mesh, float phase) {
        int rgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        program.apply();
        try {
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            mesh.drawGroup(3, parts, phase);
        } finally {
            GL20.glBlendEquationSeparate(rgb, alpha);
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
        }
    }

    private record Frame(float phase, float load) {
        static final Frame COLD = new Frame(0f, 0f);
    }

    private static final class Clock {
        long fence = NONE, resumed = NONE, tick = NONE;
        boolean cut;
        void cut(long pulse) {
            cut = true;
            fence = Math.max(fence, pulse);
            resumed = NONE;
        }

        Frame sample(long now, float partial, long source, long pulse, boolean allow) {
            if (now < tick) { fence = resumed = NONE; cut = false; }
            tick = now;
            if (!allow) { cut(pulse); return Frame.COLD; }
            if (source == NONE || pulse == NONE || pulse > now + 6 || source > now) return Frame.COLD;
            if (cut) {
                if (pulse <= fence || pulse < now - Spq4Presentation.RENEW) return Frame.COLD;
                resumed = pulse;
                cut = false;
            }
            long start = Math.max(source, resumed);
            double elapsed = now - start + (double) partial;
            if (elapsed < 0) return Frame.COLD;
            // At most one predicted boundary, and only with a recently paid server tick.
            // The next actual server cycle stamp takes over when it arrives.
            if (elapsed >= Spq4Presentation.PERIOD) {
                if (elapsed >= Spq4Presentation.PERIOD * 2 || pulse < start + Spq4Presentation.PERIOD - Spq4Presentation.RENEW)
                    return Frame.COLD;
                elapsed -= Spq4Presentation.PERIOD;
            }
            float load = (float)Math.max(0, Math.min(1, Math.min(elapsed / Spq4Presentation.ATTACK,
                    (Spq4Presentation.PERIOD - elapsed) / Spq4Presentation.RELEASE)));
            return new Frame((float)(elapsed / Spq4Presentation.PERIOD), load);
        }
    }

    private record ChunkCells(int x, int z, ArrayList<BlockPos> cells) {}

    private static final class Motion {
        final DraconicModel.Placement site;
        final int epoch;
        final Spq4Mesh mesh;
        final Clock clock = new Clock();
        final Map<Long, ChunkCells> chunks = new HashMap<>();
        final BlockPos[] fringe;
        final LongOpenHashSet cellKeys = new LongOpenHashSet();
        long tick = NONE, extraTick = NONE;
        boolean clear, exact;
        float sky, block;

        Motion(DraconicModel.Placement site, int epoch, Spq4Mesh mesh) {
            this.site = site; this.epoch = epoch; this.mesh = mesh;
            for (var pos : mesh.cells) {
                var b = convert(pos);
                cellKeys.add(b.asLong());
                int x = b.getX() >> 4, z = b.getZ() >> 4;
                long k = ((long)x << 32) | (z & 0xffffffffL);
                chunks.computeIfAbsent(k, ignored -> new ChunkCells(x,z,new ArrayList<>())).cells.add(b);
            }
            fringe = new BlockPos[mesh.fringe.length];
            for (int i = 0; i < fringe.length; i++) fringe[i] = convert(mesh.fringe[i]);
        }

        private BlockPos convert(BlockPos b) {
            return BlockPos.of(site.pos(b.getX(), b.getY(), b.getZ()));
        }

        boolean clear(ClientLevel level, long now) {
            if (tick == now) return clear;
            tick = now;
            for (var group : chunks.values()) {
                var chunk = level.getChunkSource().getChunkNow(group.x,group.z);
                if (chunk == null) return exact = clear = false;
                for (var p : group.cells) if (!chunk.getBlockState(p).isAir()) return exact = clear = false;
            }
            if (!exact || extraTick == NONE || now < extraTick || now - extraTick >= 5) {
                extraTick = now;
                clear = noNeighbourIntrusion(level);
            }
            exact = true;
            if (!clear) return false;
            float a = 0, b = 0;
            int n = 0;
            for (int[] q : LIGHT) {
                var cell = BlockPos.of(site.pos(q[0],q[1],q[2]));
                if (!level.hasChunkAt(cell)) continue;
                a += level.getBrightness(LightLayer.SKY,cell);
                b += level.getBrightness(LightLayer.BLOCK,cell);
                n++;
            }
            sky = n == 0 ? 0 : a / (15 * n);
            block = n == 0 ? 0 : b / (15 * n);
            return true;
        }

        private boolean noNeighbourIntrusion(ClientLevel level) {
            for (var p : fringe) {
                if (!level.hasChunkAt(p)) return false;
                var state = level.getBlockState(p);
                if (state.isAir()) continue;
                var shape = state.getCollisionShape(level,p);
                if (shape.isEmpty()) continue;
                var b = shape.bounds();
                if (b.minX >= 0 && b.minY >= 0 && b.minZ >= 0 && b.maxX <= 1 && b.maxY <= 1 && b.maxZ <= 1) continue;
                var moved = b.move(p);
                for (var near : BlockPos.betweenClosed(p.offset(-1,-1,-1), p.offset(1,1,1)))
                    if (cellKeys.contains(near.asLong()) && moved.intersects(new AABB(near))) return false;
            }
            return true;
        }
    }
}

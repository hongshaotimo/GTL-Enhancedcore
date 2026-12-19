
package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.EicV1Presentation;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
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

/** Formed-only local hardware; neither JEI nor render paths touch blocks or production. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EicV1Renderer {
    private static final long NONE = EicV1Presentation.NONE;
    private static final int[][] LIGHT = {{0,2,2}, {-3,1,1}, {3,1,1}, {0,4,3}, {0,2,5}};
    private static final MachineResidency.Asset<EicV1Mesh> ASSET = new MachineResidency.Asset<>(EicV1Mesh::new,
            ignored -> {}, 1, MachineTexture.Spec.atlas(GTLEnhancedcore.id("textures/formed/" + EicV1Mesh.NAME + ".png")));
    private static final Map<WorkableMultiblockMachine, Chamber> CHAMBERS = new WeakHashMap<>();
    private static WeakReference<ClientLevel> levelRef = new WeakReference<>(null);
    private static ShaderInstance program;
    private static int parts = -1;

    private EicV1Renderer() {}

    public static MachineResidency.Asset<?> previewAsset() { return ASSET; }
    public record Layout(Vec3 center, Matrix4f basis, AABB bounds) {}

    private static AABB bounds(DraconicModel.Placement p, Matrix4f basis) {
        var lower = new Vector3f();
        var upper = new Vector3f();
        basis.transformAab(new Vector3f(-5.5f, -1.5f, -.5f), new Vector3f(5.5f, 6.5f, 7.5f), lower, upper);
        return new AABB(lower.x, lower.y, lower.z, upper.x, upper.y, upper.z).move(p.center());
    }

    public static Layout layout(MultiblockControllerMachine machine) {
        var p = EicV1Structure.placement(machine);
        if (p == null) return null;
        var basis = p.basis();
        return new Layout(p.center(), basis, bounds(p, basis));
    }

    @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
        program = null;
        parts = -1;
        CHAMBERS.clear();
        levelRef.clear();
        if (!EicV1Structure.enabled()) return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(EicV1Mesh.NAME),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), shader -> {
                int at = GL20.glGetUniformLocation(shader.getId(), "Parts[0]");
                if (at < 0) return;
                for (var name : new String[]{"ModelViewMat", "ProjMat", "SunVS", "UpVS", "AmbientRGB",
                        "DirectRGB", "Phase", "Load", "EmissionGain"}) if (shader.getUniform(name) == null) return;
                parts = at;
                program = shader;
                ASSET.enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.warn("EIC-V1 shader unavailable; retaining the real block structure", error);
        }
    }

    static void world(RenderLevelStageEvent event, Matrix4f view, WorkableMultiblockMachine[] machines) {
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (levelRef.get() != level) { CHAMBERS.clear(); levelRef = new WeakReference<>(level); }
        if (level == null || program == null) return;
        long now = level.getGameTime();
        float partial = mc.isPaused() ? 0f : Math.max(0f, Math.min(Math.nextDown(1f), event.getPartialTick()));
        boolean fx = GalaxyEffectSettings.quality() > 0;
        var eye = event.getCamera().getPosition();
        var draws = new ArrayList<Draw>();
        for (var m : machines) {
            if (!EicV1Structure.target(m.getDefinition().getId())) continue;
            var state = EicV1Presentation.of(m);
            if (state == null || !m.isFormed() || m.getLevel() != level || m.getHolder().self().isRemoved()) {
                CHAMBERS.remove(m);
                continue;
            }
            var site = EicV1Structure.placement(m);
            if (site == null) { CHAMBERS.remove(m); continue; }
            var c = CHAMBERS.get(m);
            if (c == null || c.epoch != state.formation() || !c.site.equals(site)) {
                c = new Chamber(site, state.formation());
                CHAMBERS.put(m, c);
            }
            if (IGTLRenderDisabled.isRenderDisabled(m) || !MachineView.visible(event, c.bounds)) {
                c.clock.cut(state.paid());
                continue;
            }
            var mesh = ASSET.model();
            if (mesh == null) {
                // Cold preparation is not an interruption. A real one-tick job may
                // occur while the initial asynchronous mesh upload is still finishing.
                if (c.mesh != null || ASSET.failed()) c.clock.cut(state.paid());
                continue;
            }
            if (!c.clear(level, mesh, now)) {
                c.clock.cut(state.paid());
                continue;
            }
            var logic = m.getRecipeLogic();
            var motion = c.clock.sample(now, partial, state.start(), state.paid(), fx
                    && logic != null && logic.isWorkingEnabled() && !logic.isWaiting());
            draws.add(new Draw(c, mesh, motion, c.bounds.getCenter().distanceToSqr(eye)));
        }
        if (draws.isEmpty()) return;
        if (!depthPresent()) {
            for (var draw : draws) draw.chamber.clock.cut(draw.chamber.clock.seenPaid);
            return;
        }
        float day = level.dimensionType().hasSkyLight() ? Math.max(0f, Math.min(1f, level.getSkyDarken(partial))) : 0f;
        float angle = level.getTimeOfDay(partial) * (float) (2 * Math.PI);
        var sun = view.transformDirection(new Vector3f(-(float)Math.sin(angle), (float)Math.cos(angle), -.36f)).normalize();
        var up = view.transformDirection(new Vector3f(0, 1, 0)).normalize();
        var frame = new Matrix4f();
        try (var pass = new GiantMachinePass()) {
            pass.bind(program, ASSET.texture(0), event.getProjectionMatrix(), 1f);
            for (var draw : draws) {
                var c = draw.chamber;
                GiantMachinePass.worldFrame(frame, view, eye, c.site.origin(), c.basis);
                uniforms(frame, sun, up, day * c.sky, c.block, draw.motion, fx);
                opaque(draw.mesh, c.basis, draw.motion);
            }
            // Native opaque depth first, then all five-group opaque hardware, finally the alpha field.
            draws.sort(Comparator.comparingDouble(Draw::distance).reversed());
            for (var draw : draws) {
                if (!draw.motion.field()) continue;
                var c = draw.chamber;
                GiantMachinePass.worldFrame(frame, view, eye, c.site.origin(), c.basis);
                uniforms(frame, sun, up, day * c.sky, c.block, draw.motion, fx);
                field(draw.mesh, draw.motion.phase);
            }
        }
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (program == null || !depthPresent()) return;
        var mesh = ASSET.model();
        if (mesh == null) return;
        var view = RenderSystem.getModelViewMatrix();
        try (var pass = new GiantMachinePass()) {
            pass.bind(program, ASSET.texture(0), projection, 1f);
            uniforms(frame, view.transformDirection(new Vector3f(.39f,.81f,-.43f)).normalize(),
                    view.transformDirection(new Vector3f(0,1,0)).normalize(), 1f, 0f, Frame.PARK,
                    GalaxyEffectSettings.quality() > 0);
            opaque(mesh, basis, Frame.PARK);
        }
    }

    private static boolean depthPresent() {
        if (GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == 0) return GL11.glGetInteger(GL11.GL_DEPTH_BITS) > 0;
        return GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_NONE;
    }

    private static void uniforms(Matrix4f frame, Vector3f sun, Vector3f up, float sky, float block,
                                 Frame state, boolean fx) {
        program.safeGetUniform("ModelViewMat").set(frame);
        program.safeGetUniform("SunVS").set(sun);
        program.safeGetUniform("UpVS").set(up);
        program.safeGetUniform("AmbientRGB").set(Math.max(.067f + .553f*sky, .71f*block),
                Math.max(.074f + .606f*sky, .55f*block), Math.max(.088f + .662f*sky, .38f*block));
        program.safeGetUniform("DirectRGB").set(.97f*sky, .91f*sky, .86f*sky);
        program.safeGetUniform("Phase").set(state.phase);
        program.safeGetUniform("Load").set(state.load);
        program.safeGetUniform("EmissionGain").set(fx ? 1f : 0f);
    }

    private static void opaque(EicV1Mesh mesh, Matrix4f basis, Frame state) {
        int winding = GL11.glGetInteger(GL11.GL_FRONT_FACE);
        program.apply();
        try {
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            GL11.glFrontFace(basis.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
            for (int i = 0; i < 3; i++) mesh.draw(i, parts, state.phase);
            if (state.phase >= EicV1Mesh.CHARGE_FROM && state.phase <= EicV1Mesh.CHARGE_TO)
                mesh.draw(3, parts, state.phase);
        } finally {
            GL11.glFrontFace(winding);
            RenderSystem.disableCull();
        }
    }

    private static void field(EicV1Mesh mesh, float phase) {
        int rgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), alpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        program.apply();
        try {
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            mesh.draw(4, parts, phase);
        } finally {
            GL20.glBlendEquationSeparate(rgb, alpha);
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
        }
    }

    private record Frame(float phase, float load) {
        static final Frame PARK = new Frame(0f, 0f);
        boolean field() { return load > 0f && phase >= EicV1Mesh.FIELD_FROM && phase <= EicV1Mesh.FIELD_TO; }
    }

    private record Draw(Chamber chamber, EicV1Mesh mesh, Frame motion, double distance) {}

    private static final class Clock {
        long last = NONE, fence = NONE, resumed = NONE, seenPaid = NONE;
        boolean stopped;
        void cut(long paid) {
            stopped = true;
            fence = Math.max(fence, paid);
            resumed = NONE;
        }

        Frame sample(long now, float partial, long source, long paid, boolean allow) {
            if (now < last) { fence = resumed = NONE; stopped = false; }
            last = now;
            seenPaid = paid;
            if (!allow) { cut(paid); return Frame.PARK; }
            if (source == NONE || paid == NONE || source > now || paid > now + 6 || paid < source) return Frame.PARK;
            if (stopped) {
                // Merely returning to the scene doesn't re-trigger an earlier real recipe.
                if (paid <= fence || paid < now - EicV1Presentation.RENEW || paid > now) return Frame.PARK;
                resumed = paid;
                stopped = false;
            }
            long start = Math.max(source, resumed);
            double elapsed = now - start + (double) partial;
            if (elapsed < 0 || elapsed >= EicV1Presentation.PERIOD) return Frame.PARK;
            float load = (float)Math.min(1, Math.min(elapsed / 4.0, (EicV1Presentation.PERIOD - elapsed) / 8.0));
            return new Frame((float)(elapsed / EicV1Presentation.PERIOD), load);
        }
    }

    private static final class Chamber {
        final DraconicModel.Placement site;
        final int epoch;
        final Matrix4f basis;
        final AABB bounds;
        final Clock clock = new Clock();
        EicV1Mesh mesh;
        BlockPos[] cells, perimeter;
        AABB[] sweep;
        long sampled = NONE;
        boolean clear;
        float sky, block;

        Chamber(DraconicModel.Placement site, int epoch) {
            this.site = site;
            this.epoch = epoch;
            basis = site.basis();
            bounds = EicV1Renderer.bounds(site, basis);
        }

        private BlockPos world(int x, int y, int z) { return BlockPos.of(site.pos(x,y,z)); }

        private void adopt(EicV1Mesh model) {
            mesh = model;
            sampled = NONE;
            cells = new BlockPos[model.air.length];
            sweep = new AABB[cells.length];
            var around = new HashSet<BlockPos>();
            for (int i = 0; i < cells.length; i++) {
                var local = model.air[i];
                var pos = cells[i] = world(local.getX(), local.getY(), local.getZ());
                sweep[i] = new AABB(pos);
                for (var p : BlockPos.betweenClosed(pos.offset(-1,-1,-1), pos.offset(1,1,1))) around.add(p.immutable());
            }
            for (var pos : cells) around.remove(pos);
            perimeter = around.toArray(BlockPos[]::new);
        }

        boolean clear(ClientLevel level, EicV1Mesh next, long tick) {
            if (mesh != next) adopt(next);
            if (tick == sampled) return clear;
            sampled = tick;
            clear = false;
            // These checked volumes are for the visual layer only, never extra formation rules.
            for (var pos : cells) if (!level.hasChunkAt(pos) || !level.getBlockState(pos).isAir()) return false;
            for (var pos : perimeter) {
                if (!level.hasChunkAt(pos)) return false;
                var state = level.getBlockState(pos);
                if (state.isAir()) continue;
                var shape = state.getCollisionShape(level, pos);
                if (shape.isEmpty()) continue;
                var b = shape.bounds();
                if (b.minX >= 0 && b.minY >= 0 && b.minZ >= 0 && b.maxX <= 1 && b.maxY <= 1 && b.maxZ <= 1)
                    continue;
                var extra = b.move(pos);
                for (var cell : sweep) if (extra.intersects(cell)) return false;
            }
            sky = block = 0f;
            for (var a : LIGHT) {
                var pos = world(a[0],a[1],a[2]);
                if (!level.hasChunkAt(pos)) continue;
                sky += level.getBrightness(LightLayer.SKY, pos);
                block += level.getBrightness(LightLayer.BLOCK, pos);
            }
            sky /= LIGHT.length * 15f;
            block /= LIGHT.length * 15f;
            return clear = true;
        }
    }
}

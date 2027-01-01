package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.NeutronY1Presentation;
import com.gtl.enhancedcore.common.machine.NeutronY1VisualState;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.NeutronActivatorY1;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.gtlcore.gtlcore.common.machine.multiblock.noenergy.NeutronActivatorMachine;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/** Height-aware display for the ordinary activator. No block mask and no server interaction. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class NeutronY1Renderer {
    public static final int PREVIEW_HEIGHT = 8;
    private static final MachineResidency.Asset<NeutronY1Mesh> ASSET = new MachineResidency.Asset<>(
            NeutronY1Mesh::new, ignored -> {}, 1,
            MachineTexture.Spec.atlas(GTLEnhancedcore.id(NeutronY1Mesh.TEXTURE)));
    private static final WeakHashMap<NeutronActivatorMachine, Clock> CLOCKS = new WeakHashMap<>();
    private static ShaderInstance shader;
    private static int parts = -1;
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);

    private NeutronY1Renderer() {}
    public static MachineResidency.Asset<?> previewAsset() { return ASSET; }

    @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
        CLOCKS.clear();
        world.clear();
        shader = null;
        parts = -1;
        if (!com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures()) return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), GTLEnhancedcore.id(NeutronY1Mesh.NAME),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                int where = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                if (where < 0 || loaded.getUniform("Nva") == null || loaded.getUniform("ColumnHeight") == null) return;
                parts = where;
                shader = loaded;
                ASSET.enable();
            });
        } catch (IOException | RuntimeException error) {
            GTLEnhancedcore.LOGGER.error("Loading NVA-Y1.1 attachment shader", error);
        }
    }

    public record Layout(DraconicModel.Placement placement, AABB bounds) {}

    public static Layout layout(MultiblockControllerMachine machine, int height) {
        if (height < 4 || height > 200 || !NeutronActivatorY1.enabled(machine)) return null;
        var site = NeutronActivatorY1.placement(machine);
        var lo = new Vector3f();
        var hi = new Vector3f();
        site.basis().transformAab(new Vector3f(-4.5f, -1.5f, -.5f),
                new Vector3f(4.5f, height + 4.5f, 6.5f), lo, hi);
        return new Layout(site, new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(site.center()));
    }

    static void world(RenderLevelStageEvent event, Matrix4f view, WorkableMultiblockMachine[] machines) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (world.get() != level) { CLOCKS.clear(); world = new WeakReference<>(level); }
        if (level == null || shader == null) return;
        float partial = mc.isPaused() ? 0 : Math.max(0, Math.min(Math.nextDown(1f), event.getPartialTick()));
        var eye = event.getCamera().getPosition();
        var projection = event.getProjectionMatrix();
        long tick = level.getGameTime();
        boolean effects = GalaxyEffectSettings.quality() > 0;
        float daylight = level.dimensionType().hasSkyLight() ? Math.max(0, level.getSkyDarken(partial)) : 0;
        float sunAngle = level.getTimeOfDay(partial) * (float) (Math.PI * 2);
        var sun = view.transformDirection(new Vector3f(-(float) Math.sin(sunAngle), (float) Math.cos(sunAngle), -.29f)).normalize();
        var up = view.transformDirection(new Vector3f(0, 1, 0)).normalize();
        try (var pass = new GiantMachinePass()) {
            for (var item : machines) {
                if (!(item instanceof NeutronActivatorMachine machine)) continue;
                var info = NeutronY1Presentation.of(machine);
                if (info == null || !machine.isFormed() || machine.getLevel() != level || machine.getHolder().self().isRemoved()
                        || IGTLRenderDisabled.isRenderDisabled(machine)) { CLOCKS.remove(machine); continue; }
                var layout = layout(machine, info.height());
                if (layout == null) { CLOCKS.remove(machine); continue; }
                var asset = ASSET.model();
                if (asset == null || !GiantMachinePass.visible(event, machine, layout.bounds())) {
                    CLOCKS.remove(machine);
                    continue;
                }
                var c = CLOCKS.computeIfAbsent(machine, ignored -> new Clock());
                var site = layout.placement();
                if (c.site == null || !c.site.equals(site) || c.formation != info.formation() || c.tick > tick) {
                    c.reset();
                    c.site = site;
                    c.formation = info.formation();
                }
                c.advance(machine, info, tick, effects);
                if (c.sampled == Long.MIN_VALUE || tick - c.sampled >= 10 || tick < c.sampled) {
                    c.sampled = tick;
                    c.light(level, site, info.height());
                }
                var center = site.center();
                var basis = site.basis();
                var frame = new Matrix4f();
                GiantMachinePass.worldFrame(frame, view, eye, center.x, center.y, center.z, basis);
                draw(pass, asset, c.animation, frame, basis, projection, sun, up,
                        c.sky * daylight, c.block, partial, effects);
            }
        }
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        preview(frame, basis, projection, PREVIEW_HEIGHT);
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection, int height) {
        var model = ASSET.model();
        if (model == null || shader == null) return;
        var animation = new NeutronY1VisualState();
        animation.tick(true, height, 0, false, NeutronY1VisualState.Event.IDLE, false);
        try (var pass = new GiantMachinePass()) {
            draw(pass, model, animation, frame, basis, projection, new Vector3f(.45f, .83f, -.38f),
                    new Vector3f(0, 1, 0), 1, 0, 0, false);
        }
    }

    private static void draw(GiantMachinePass pass, NeutronY1Mesh model, NeutronY1VisualState animation,
                             Matrix4f frame, Matrix4f basis, Matrix4f projection, Vector3f sun, Vector3f up,
                             float sky, float block, float shuttle, boolean effects) {
        pass.bind(shader, ASSET.texture(0), projection, 1);
        shader.safeGetUniform("ModelViewMat").set(frame);
        shader.safeGetUniform("SunVS").set(sun);
        shader.safeGetUniform("UpVS").set(up);
        shader.safeGetUniform("AmbientRGB").set(Math.max(.058f + .622f * sky, .65f * block),
                Math.max(.063f + .657f * sky, .51f * block), Math.max(.078f + .722f * sky, .37f * block));
        shader.safeGetUniform("DirectRGB").set(.96f * sky, .91f * sky, .82f * sky);
        int front = GL11.glGetInteger(GL11.GL_FRONT_FACE);
        try {
            RenderSystem.enableCull();
            GL11.glFrontFace(basis.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
            model.draw(shader, parts, animation, shuttle, effects ? 1 : 0, effects);
        } finally {
            GL11.glFrontFace(front);
            RenderSystem.disableCull();
        }
    }

    private static class Clock {
        final NeutronY1VisualState animation = new NeutronY1VisualState();
        DraconicModel.Placement site;
        long tick = Long.MIN_VALUE, seen = NeutronY1Presentation.NONE, sampled = Long.MIN_VALUE;
        int formation;
        float sky, block;
        boolean fx;
        NeutronY1VisualState.Event lastEvent;

        void reset() {
            animation.reset();
            tick = seen = sampled = Long.MIN_VALUE;
            lastEvent = null;
        }

        void advance(NeutronActivatorMachine machine, NeutronY1Presentation input, long now, boolean effects) {
            var logic = machine.getRecipeLogic();
            boolean suspend = logic == null || !logic.isWorkingEnabled();
            boolean block = logic != null && logic.isWaiting();
            long pulse = input.work();
            long stopped = input.interrupted();
            boolean fresh = pulse != NeutronY1Presentation.NONE && pulse <= now + 6 && pulse >= now - 10
                    && (stopped == NeutronY1Presentation.NONE || pulse >= stopped);
            var event = suspend ? NeutronY1VisualState.Event.SUSPEND
                    : block ? NeutronY1VisualState.Event.BLOCKED
                    : !fresh && stopped != NeutronY1Presentation.NONE && stopped >= now - 12
                            ? NeutronY1VisualState.Event.INSUFFICIENT
                    : fresh && pulse != seen ? NeutronY1VisualState.Event.ADVANCED : NeutronY1VisualState.Event.IDLE;
            boolean cut = event == NeutronY1VisualState.Event.BLOCKED || event == NeutronY1VisualState.Event.SUSPEND
                    || event == NeutronY1VisualState.Event.INSUFFICIENT;
            if (tick == now && fx == effects && (!cut || event == lastEvent)) return;
            if (tick != Long.MIN_VALUE && now - tick > 10) animation.reset();
            boolean charging = input.charge() != NeutronY1Presentation.NONE && input.charge() >= now - 5
                    && input.charge() <= now + 6;
            animation.tick(true, input.height(), machine.getEV(), charging, event, effects);
            fx = effects;
            lastEvent = event;
            tick = now;
            if (fresh) seen = pulse;
        }

        void light(ClientLevel level, DraconicModel.Placement p, int h) {
            int[][] probes = {{-3, 3, -1}, {3, h / 2 + 1, 1}, {0, h + 4, 5}, {-3,h / 2 + 1,6}, {0, 3, 7}};
            int a = 0, b = 0, n = 0;
            for (int[] q : probes) {
                var cell = BlockPos.of(p.pos(q[0], q[1], q[2]));
                if (!level.hasChunkAt(cell)) continue;
                a += level.getBrightness(LightLayer.SKY, cell);
                b += level.getBrightness(LightLayer.BLOCK, cell);
                n++;
            }
            sky = n > 0 ? a / (15f * n) : 0;
            block = n > 0 ? b / (15f * n) : 0;
        }
    }
}

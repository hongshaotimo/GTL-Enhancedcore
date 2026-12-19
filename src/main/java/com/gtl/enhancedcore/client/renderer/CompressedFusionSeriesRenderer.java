package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesVisual;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.PackedShm;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * CFR-01. Separate client-only subscriber. No mixin, collision, base-model replacement,
 * vanilla-ring callback, or original-machine lighting override. Geometry is additive by actual stage.
 */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class CompressedFusionSeriesRenderer {
    private static final String NAME = "compressed_fusion_reactor_series";
    private static final ResourceLocation TARGET = GTLEnhancedcore.id(NAME);
    private static final String MESH_SHA = "1e978f651650df73b07d841738607059c1349f82f5fb455c87842b156c9c7bfd";
    private static final String LAYOUT_SHA = "26932a67cd4775b0981bb1d4f0fe9cf7bb416e88218c3580294d70b32fa4563f";
    private static final int[] STAGE = {1,1,1,1,1,2,2,3,3,4,4,5,5,5};
    private static final int[] MODE = {0,1,2,3,4,0,2,0,5,0,5,0,2,5};
    private static final int[] SPIN = {0,1,-2,-1,2,0,1,0,0,0,0,0,1,0};
    private static final int[] AIR = {883,548,140,262,244};
    // Render bounds include the static shell, rigid sweep and service trim; not used as a collision box.
    private static final int[] HEIGHT = {13,15,20,25,28};
    private static final int[] HALF_WIDTH = {24,28,28,28,28};
    private static final MachineResidency.Asset<Model> ASSET = new MachineResidency.Asset<>(
            Model::new, next -> {}, 1,
            MachineTexture.Spec.atlas(GTLEnhancedcore.id("textures/formed/" + NAME + ".png")));
    private static final Map<CompressedFusionSeriesVisual, Motion> CLOCKS = new WeakHashMap<>();
    private static final Matrix4f VIEW = new Matrix4f();
    private static ShaderInstance program;
    private static boolean ready;
    private CompressedFusionSeriesRenderer() {}

    @Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}
        @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
            program = null;
            ready = false;
            CLOCKS.clear();
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), TARGET,
                        DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                    for (String n : new String[]{"Phase","Turns","Load","EyeLocal","UpLocal","KeyLocal",
                            "LightRGB","Emission","ProjMat","ModelViewMat"}) {
                        if (loaded.getUniform(n) == null) {
                            GTLEnhancedcore.LOGGER.warn("CFR-01: missing uniform {}", n);
                            return;
                        }
                    }
                    program = loaded;
                    ASSET.enable();
                });
            } catch (IOException | RuntimeException ex) {
                GTLEnhancedcore.LOGGER.error("CFR-01: shader unavailable; leaving hardware blocks intact", ex);
            }
        }
    }

    private static JsonObject json(ResourceProvider provider, String suffix) throws IOException {
        try (var r = new InputStreamReader(provider.open(
                GTLEnhancedcore.id("formed_metadata/" + NAME + suffix)), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(r).getAsJsonObject();
        }
    }

    private static final class Model {
        final ShmMesh[] meshes = new ShmMesh[STAGE.length];
        final BlockPos[][] required = new BlockPos[AIR.length][];
        Model(MachineUpload<Model> resources) throws IOException {
            var meta = json(resources, ".json");
            var cells = json(resources, ".cells.json");
            if (!"CFR-01".equals(meta.get("schema").getAsString())
                    || !"CFR-01".equals(cells.get("schema").getAsString())
                    || !TARGET.toString().equals(meta.get("machine").getAsString())
                    || !TARGET.toString().equals(cells.get("machine").getAsString())
                    || !MESH_SHA.equals(meta.get("sha256").getAsString())
                    || !MESH_SHA.equals(cells.get("meshSHA").getAsString())
                    || !LAYOUT_SHA.equals(cells.get("layoutSHA").getAsString()))
                throw new IOException("CFR-01 metadata does not match the active shape");
            var groups = meta.getAsJsonArray("groups");
            if (groups.size() != STAGE.length) throw new IOException("Wrong CFR batch count");
            byte[] payload;
            try (var raw = resources.open(GTLEnhancedcore.id("models/formed/" + NAME + ".bin.gz"))) {
                payload = DirectSeriesMeshIntegrity.read(raw, 2_100_000, 6943582,
                        "3be8331cbfebd0ba0356ae2809e3908e6fce74bfd38694ab9e0268b719e62a47");
            }
            int faces = 0;
            try (var in = PackedShm.open(new ByteArrayInputStream(payload))) {
                if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != meshes.length
                        || in.readUnsignedShort() != meshes.length || in.readUnsignedShort() != 0)
                    throw new IOException("Invalid CFR-01 SHM1 header");
                for (int i = 0; i < meshes.length; i++) {
                    resources.check();
                    var group = groups.get(i).getAsJsonObject();
                    meshes[i] = ShmMesh.read(in, resources);
                    int triangles = meshes[i].indexCount() / 3;
                    faces += triangles;
                    if (group.get("tier").getAsInt() != STAGE[i] || group.get("mode").getAsInt() != MODE[i]
                            || group.get("turns").getAsInt() != SPIN[i] || group.get("triangles").getAsInt() != triangles)
                        throw new IOException("CFR-01 batch mismatch " + i);
                }
                if (faces != 142132 || in.read() != -1) throw new IOException("Invalid CFR-01 trailer");
            }
            var tiers = cells.getAsJsonArray("stages");
            if (tiers.size() != AIR.length) throw new IOException("CFR-01 clearance count");
            var positions = new ArrayList<BlockPos>();
            var seen = new HashSet<BlockPos>();
            for (int i = 0; i < AIR.length; i++) {
                var extra = tiers.get(i).getAsJsonArray();
                if (extra.size() != AIR[i]) throw new IOException("CFR-01 clearance stage " + (i + 1));
                for (var item : extra) {
                    var p = item.getAsJsonArray();
                    if (p.size() != 3) throw new IOException("CFR-01 bad cell");
                    int x = p.get(0).getAsInt(), y = p.get(1).getAsInt(), z = p.get(2).getAsInt();
                    var offset = new BlockPos(x, y, z);
                    if (x < -28 || x > 28 || y < -2 || y >= HEIGHT[i]-2 || z < -52 || z > 4 || !seen.add(offset))
                        throw new IOException("CFR-01 out-of-envelope or duplicate cell");
                    positions.add(offset);
                }
                required[i] = positions.toArray(BlockPos[]::new);
            }
        }
    }

    /** No guessed north rotation: use the exact column/row/aisle directions used by BlockPattern. */
    private static DraconicModel.Placement placement(WorkableMultiblockMachine machine) {
        var p = (BlockPatternAccessor) machine.getPattern();
        var f = machine.getFrontFacing();
        var u = machine.getUpwardsFacing();
        boolean flip = machine.isFlipped();
        return new DraconicModel.Placement(machine.getPos(),
                p.enhanced$chamberOffset(1,0,0,f,u,flip),
                p.enhanced$chamberOffset(0,1,0,f,u,flip),
                p.enhanced$chamberOffset(0,0,1,f,u,flip));
    }

    private static AABB bounds(DraconicModel.Placement site, int tier) {
        int radius = HALF_WIDTH[tier - 1];
        var a = new Vector3f();
        var b = new Vector3f();
        site.basis().transformAab(new Vector3f(-radius-.7f, -2.5f, -49.5f),
                new Vector3f(radius+.7f, HEIGHT[tier-1]-2.5f, 1.5f), a, b);
        return new AABB(a.x, a.y, a.z, b.x, b.y, b.z).move(site.center());
    }

    private static final class Motion {
        final DraconicModel.Placement site;
        final int tier;
        final BlockPos[] air;
        final BlockPos[] world;
        final BlockPos[] probes;
        double phase, load, previous = Double.NaN;
        long sample = Long.MIN_VALUE, extended = Long.MIN_VALUE;
        boolean clear;
        float sky, block;

        Motion(DraconicModel.Placement site, int tier, BlockPos[] air) {
            this.site = site;
            this.tier = tier;
            this.air = air;
            world = new BlockPos[air.length];
            for (int i = 0; i < world.length; i++) {
                var p = air[i];
                world[i] = BlockPos.of(site.pos(p.getX(), p.getY(), p.getZ()));
            }
            int y = HEIGHT[tier-1]-2, r = HALF_WIDTH[tier-1] + 1;
            probes = new BlockPos[]{
                    BlockPos.of(site.pos(0, 3, 1)), BlockPos.of(site.pos(0, y, -24)),
                    BlockPos.of(site.pos(-r, 5, -24)), BlockPos.of(site.pos(r, 5, -24)),
                    BlockPos.of(site.pos(0, 5, -49)), BlockPos.of(site.pos(0, 5, -24)),
                    BlockPos.of(site.pos(0, 15, -24))};
        }

        boolean unobstructed(ClientLevel level, long tick) {
            if (tick == sample) return clear;
            sample = tick;
            // Exact air is mandatory in the native pattern too. Only inspect currently loaded chunks.
            for (var p : world) {
                if (!level.hasChunkAt(p) || !level.getBlockState(p).isAir()) return clear = false;
            }
            // A neighbouring mod can expose collision OUTSIDE its own cell. Use the same guard as ABS.
            if (!clear || tick < extended || extended == Long.MIN_VALUE || tick - extended >= 20) {
                extended = tick;
                if (!FactoryAttachmentRenderer.clear(level, site, air)) return clear = false;
            }
            int s = 0, b = 0, count = 0;
            for (var p : probes) if (level.hasChunkAt(p)) {
                s += level.getBrightness(LightLayer.SKY, p);
                b += level.getBrightness(LightLayer.BLOCK, p);
                count++;
            }
            sky = count == 0 ? 0 : s / (15f * count);
            block = count == 0 ? 0 : b / (15f * count);
            return clear = true;
        }

        void reset() { phase = load = 0.; previous = Double.NaN; }

        void animate(long tick, float partial, long pulse, boolean effects, boolean paused) {
            if (!effects) { reset(); return; }
            if (paused) return;
            double now = tick + (double)partial;
            if (Double.isNaN(previous) || now < previous || now - previous > 40.) {
                reset();
                previous = now - 1.;
            }
            double dt = now - previous;
            previous = now;
            double old = load;
            if (pulse == Long.MIN_VALUE) load = 0.;
            else if (pulse <= tick + 2 && tick - pulse < 20) load = Math.min(1., load + dt / 9.);
            else load = Math.max(0., load - dt / 14.);
            phase += dt * ((1. - .5 * (old + load)) / 720. + .5 * (old + load) / 120.);
            phase -= Math.floor(phase);
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            CLOCKS.clear();
            ready = false;
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        var stage = event.getStage();
        boolean frame = stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
        if (!frame && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || program == null || MachineShaders.shadow()) return;
        if (frame) {
            VIEW.set(event.getPoseStack().last().pose());
            ready = true;
        }
        // A shader pack composites after the block entity pass. Never draw twice.
        if (!ready || frame == MachineShaders.shaderPack()) return;
        ready = false;
        var visible = CompressedFusionSeriesVisual.snapshot();
        if (visible.length == 0) return;
        var eye = event.getCamera().getPosition();
        long tick = level.getGameTime();
        float partial = mc.isPaused() ? 0 : Math.max(0, Math.min(Math.nextDown(1f), event.getPartialTick()));
        boolean effects = GalaxyEffectSettings.quality() > 0;
        float day = level.dimensionType().hasSkyLight() ? Math.min(1f, Math.max(0f, level.getSkyDarken(partial))) : 0;
        float angle = level.getTimeOfDay(partial) * (float)(Math.PI*2);
        var sun = new Vector3f(-(float)Math.sin(angle), (float)Math.cos(angle), -.29f).normalize();
        try (var pass = new GiantMachinePass()) {
            for (var visual : visible) {
                if (!(visual instanceof WorkableMultiblockMachine machine) || machine.getLevel() != level
                        || machine.getHolder().self().isRemoved() || !machine.isFormed()
                        || !TARGET.equals(machine.getDefinition().getId())
                        || IGTLRenderDisabled.isRenderDisabled(machine)) {
                    CLOCKS.remove(visual);
                    continue;
                }
                int tier = visual.fusionVisualTier();
                if (tier <= 0 || tier > 5) { CLOCKS.remove(visual); continue; }
                var site = placement(machine);
                if (!MachineView.visible(event, bounds(site, tier))) continue;
                Model model = ASSET.model();
                if (model == null) { CLOCKS.remove(visual); continue; }
                Motion motion = CLOCKS.get(visual);
                if (motion == null || motion.tier != tier || !site.equals(motion.site)) {
                    motion = new Motion(site, tier, model.required[tier - 1]);
                    CLOCKS.put(visual, motion);
                }
                if (!motion.unobstructed(level, tick)) { motion.reset(); continue; }
                motion.animate(tick, partial, visual.fusionVisualPulse(), effects, mc.isPaused());
                render(pass, model, event, eye, sun, motion, day, effects);
            }
        }
    }

    private static void render(GiantMachinePass pass, Model model, RenderLevelStageEvent event, Vec3 eye,
                               Vector3f sun, Motion state, float day, boolean effects) {
        var site = state.site;
        var basis = site.basis();
        var inverse = basis.transpose3x3(new Matrix4f());
        var frame = new Matrix4f();
        GiantMachinePass.worldFrame(frame, VIEW, eye, site.origin(), basis);
        pass.bind(program, ASSET.texture(0), event.getProjectionMatrix(), 1f);
        program.safeGetUniform("ModelViewMat").set(frame);
        program.safeGetUniform("EyeLocal").set(inverse.transformDirection(eye.subtract(site.center()).toVector3f()));
        program.safeGetUniform("KeyLocal").set(inverse.transformDirection(sun, new Vector3f()));
        program.safeGetUniform("UpLocal").set(inverse.transformDirection(new Vector3f(0,1,0)));
        float sky = day * state.sky, block = state.block;
        program.safeGetUniform("LightRGB").set(Math.max(.09f+.91f*sky, .99f*block),
                Math.max(.10f+.90f*sky, .83f*block), Math.max(.12f+.88f*sky, .65f*block));
        program.safeGetUniform("Phase").set((float)state.phase);
        program.safeGetUniform("Load").set((float)state.load);
        program.safeGetUniform("Emission").set(effects ? 1f : 0f);
        for (int i = 0; i < model.meshes.length; i++) {
            if (STAGE[i] > state.tier || (MODE[i] == 2 || MODE[i] == 4 || MODE[i] == 5) && (!effects || state.load <= .025)) continue;
            program.safeGetUniform("Turns").set((float)SPIN[i]);
            program.apply();
            model.meshes[i].draw();
        }
    }
}


package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.FusionSeriesVisual;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.PackedShm;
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

/** Native fusion hardware. Rigid movement and collision share the controller's pulse curve.
 */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class FusionSeriesRenderer {
    private static final String NAME = "fusion_reactor_series";
    private static final ResourceLocation TARGET = GTLEnhancedcore.id(NAME);
    private static final String MESH_SHA = "e989ad8e8aa365b229609330c38ef2e9ec2b9b2578199ad84ffd1866fa55997a";
    private static final String LAYOUT_SHA = "cf2bbcbfd2b3c4b7a4cb0c791e611d0908e0d5bd7608cf2a69348aa8bd18ed53";
    private static final int[] STAGE = {1,1,1, 2,2,2, 3,3, 4,4, 5,5,5};
    private static final int[] MODE = {0,1,2, 0,1,2, 0,2, 0,2, 0,1,2};
    private static final int[] SPIN = {0,1,-2, 0,-1,0, 0,0, 0,0, 0,-1,1};
    private static final int[] AIR = {563,528,1037,454,564};
    // Controller-relative FRS-1 extents include reserved air and the tier-IV return pipes.
    private static final int[] RX={9,12,18,18,19}, MINZ={-18,-20,-20,-26,-26}, MAXZ={0,2,2,2,2};
    private static final int[] HEIGHT = {8,13,19,24,31};
    private static final MachineResidency.Asset<Model> ASSET = new MachineResidency.Asset<>(
            Model::new, next -> {}, 1,
            MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/" + NAME + ".png"), 6));
    private static final Map<FusionSeriesVisual, Motion> CLOCKS = new WeakHashMap<>();
    private static ShaderInstance program;
    private FusionSeriesRenderer() {}

    public static final class Registration {
        private Registration() {}
        @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
            GTLEnhancedcore.LOGGER.info("FRS-1 shader registration");
            program = null;
            CLOCKS.clear();
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), TARGET,
                        DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                    for (String n : new String[]{"Phase","Turns","Load","EyeLocal","UpLocal","KeyLocal",
                            "LightRGB","Emission","ProjMat","ModelViewMat"}) {
                        if (loaded.getUniform(n) == null) {
                            GTLEnhancedcore.LOGGER.warn("FRS-01: missing uniform {}", n);
                            return;
                        }
                    }
                    program = loaded;
                    ASSET.enable();
                    GTLEnhancedcore.LOGGER.info("FRS-1 shader and asset enabled");
                });
            } catch (IOException | RuntimeException ex) {
                GTLEnhancedcore.LOGGER.error("FRS-01: shader unavailable; leaving hardware blocks intact", ex);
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
            if (!"FRS-1".equals(meta.get("revision").getAsString())
                    || !"FRS-01".equals(meta.get("schema").getAsString())
                    || !"FRS-01".equals(cells.get("schema").getAsString())
                    || !TARGET.toString().equals(meta.get("machine").getAsString())
                    || !TARGET.toString().equals(cells.get("machine").getAsString())
                    || !MESH_SHA.equals(meta.get("sha256").getAsString())
                    || !MESH_SHA.equals(cells.get("meshSHA").getAsString())
                    || !LAYOUT_SHA.equals(cells.get("layoutSHA").getAsString()))
                throw new IOException("FRS-01 metadata does not match the active shape");
            var groups = meta.getAsJsonArray("groups");
            if (groups.size() != STAGE.length) throw new IOException("Wrong FRS batch count");
            byte[] payload;
            try (var raw = resources.open(GTLEnhancedcore.id("models/formed/" + NAME + ".bin.gz"))) {
                payload = DirectSeriesMeshIntegrity.read(raw, 2_200_000, 7929350,
                        "674609f4ca1494f9251131481872861518590b496519ebee9e8d869e5a2d00b7");
            }
            int faces = 0;
            try (var in = PackedShm.open(new ByteArrayInputStream(payload))) {
                if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != meshes.length
                        || in.readUnsignedShort() != meshes.length || in.readUnsignedShort() != 0)
                    throw new IOException("Invalid FRS-01 SHM1 header");
                for (int i = 0; i < meshes.length; i++) {
                    resources.check();
                    var group = groups.get(i).getAsJsonObject();
                    meshes[i] = ShmMesh.read(in, resources);
                    int triangles = meshes[i].indexCount() / 3;
                    faces += triangles;
                    if (group.get("tier").getAsInt() != STAGE[i] || group.get("mode").getAsInt() != MODE[i]
                            || group.get("turns").getAsInt() != SPIN[i] || group.get("triangles").getAsInt() != triangles)
                        throw new IOException("FRS-01 batch mismatch " + i);
                }
                if (faces != 180_504 || in.read() != -1) throw new IOException("Invalid FRS-01 trailer");
            }
            var tiers = cells.getAsJsonArray("stages");
            if (tiers.size() != AIR.length) throw new IOException("FRS-01 clearance count");
            var positions = new ArrayList<BlockPos>();
            var seen = new HashSet<BlockPos>();
            for (int i = 0; i < AIR.length; i++) {
                var extra = tiers.get(i).getAsJsonArray();
                if (extra.size() != AIR[i]) throw new IOException("FRS-01 clearance stage " + (i + 1));
                for (var item : extra) {
                    var p = item.getAsJsonArray();
                    if (p.size() != 3) throw new IOException("FRS-01 bad cell");
                    int x = p.get(0).getAsInt(), y = p.get(1).getAsInt(), z = p.get(2).getAsInt();
                    var offset = new BlockPos(x, y, z);
                    if (x < -RX[i] || x > RX[i] || y < -1 || y >= HEIGHT[i]-1 || z < MINZ[i] || z > MAXZ[i] || !seen.add(offset))
                        throw new IOException("FRS-01 out-of-envelope or duplicate cell");
                    positions.add(offset);
                }
                required[i] = positions.toArray(BlockPos[]::new);
            }
        }
    }

    /** No guessed north rotation: use the exact column/row/aisle directions used by BlockPattern. */
    private static DraconicModel.Placement placement(WorkableMultiblockMachine machine) {
        return DraconicModel.Placement.patternAxes(machine);
    }

    private static AABB bounds(DraconicModel.Placement site, int tier) {
        int i = tier - 1, radius = RX[i];
        var a = new Vector3f();
        var b = new Vector3f();
        site.basis().transformAab(new Vector3f(-radius-.5f, -1.5f, MINZ[i]-.5f),
                new Vector3f(radius+.5f, HEIGHT[tier-1]-.5f, MAXZ[i]+.5f), a, b);
        return new AABB(a.x, a.y, a.z, b.x, b.y, b.z).move(site.center());
    }

    private static final class Motion {
        final DraconicModel.Placement site;
        final int tier;
        final BlockPos[] air;
        final BlockPos[] world;
        final BlockPos[] probes;
        double phase, load;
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
            int y = HEIGHT[tier-1]-1, r = RX[tier-1]+1;
            probes = new BlockPos[]{
                    BlockPos.of(site.pos(0, 2, 1)), BlockPos.of(site.pos(0, y, -9)),
                    BlockPos.of(site.pos(-r, 2, -9)), BlockPos.of(site.pos(r, 2, -9)),
                    BlockPos.of(site.pos(0, 2, MINZ[tier-1]-1)), BlockPos.of(site.pos(0, 3, -9))};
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


    }

    public static boolean prepareFrsPreview() { return ASSET.preparePreview(); }
    public static void configureFrsPreview(com.lowdragmc.lowdraglib.gui.widget.SceneWidget scene,
          com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine machine, int layer, int tier) {
        if(!(scene.getRenderer().world instanceof com.lowdragmc.lowdraglib.utils.TrackedDummyWorld)
                || !(machine.getLevel() instanceof com.lowdragmc.lowdraglib.utils.TrackedDummyWorld)) return;
        var access = (com.gtl.enhancedcore.client.preview.FormedMachinePreview.SceneAccess)scene.getRenderer();
        access.enhanced$setFormedModel(null,-1); access.enhanced$setTierFrame(null);
        if(layer!=-1 || tier<1 || tier>5 || !machine.isFormed()) return;
        var place=DraconicModel.Placement.patternAxes(machine); var envelope=bounds(place,tier);
        access.enhanced$setFormedModel(()->{
            Model m=ASSET.model(); if(m==null || program==null) return;
            var eye=place.center();
            var frame=new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix())
                    .translate((float)eye.x,(float)eye.y,(float)eye.z).mul(place.basis());
            try(var pass=new GiantMachinePass()) {
                pass.bind(program,ASSET.texture(0),com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix(),1f);
                program.safeGetUniform("ModelViewMat").set(frame);
                program.safeGetUniform("EyeLocal").set(23f,30f,33f);
                program.safeGetUniform("KeyLocal").set(.38f,.79f,-.52f);
                program.safeGetUniform("UpLocal").set(0f,1f,0f);
                program.safeGetUniform("LightRGB").set(1f,1f,1f);
                program.safeGetUniform("Phase").set(0f); program.safeGetUniform("Load").set(0f);
                program.safeGetUniform("Emission").set(1f); program.safeGetUniform("Turns").set(0f);
                program.apply();
                for(int i=0;i<m.meshes.length;i++) if(STAGE[i]<=tier && MODE[i]!=2)m.meshes[i].draw();
            }
        },Math.max(0,(int)Math.ceil(machine.getPos().getY()-envelope.minY)));
        access.enhanced$setTierFrame(envelope);
        com.gtl.enhancedcore.client.preview.FormedMachinePreview.refitTier(scene);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            CLOCKS.clear();
        }
    }

    static void draw(RenderLevelStageEvent event, Matrix4f view, FusionSeriesVisual[] visible) {
        if (program == null || visible.length == 0) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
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
                if (!motion.unobstructed(level, tick)) continue;
                var rotor = visual.rotor(tick, partial);
                motion.phase = rotor.turns(false, tick, partial);
                motion.load = effects ? rotor.load() : 0;
                render(pass, model, event, view, eye, sun, motion, day, effects);
            }
        }
    }

    private static void render(GiantMachinePass pass, Model model, RenderLevelStageEvent event, Matrix4f view, Vec3 eye,
                               Vector3f sun, Motion state, float day, boolean effects) {
        var site = state.site;
        var basis = site.basis();
        var inverse = basis.transpose3x3(new Matrix4f());
        var frame = new Matrix4f();
        GiantMachinePass.worldFrame(frame, view, eye, site.origin(), basis);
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
            if (STAGE[i] > state.tier || MODE[i] == 2 && (!effects || state.load <= .025)) continue;
            program.safeGetUniform("Turns").set((float)SPIN[i]);
            program.apply();
            model.meshes[i].draw();
        }
    }
}


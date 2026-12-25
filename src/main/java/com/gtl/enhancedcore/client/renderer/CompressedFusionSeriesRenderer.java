package com.gtl.enhancedcore.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesVisual;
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
public final class CompressedFusionSeriesRenderer {
    private static final String NAME = "compressed_fusion_reactor_series";
    private static final ResourceLocation TARGET = GTLEnhancedcore.id(NAME);
    private static final String MESH_SHA = "ad78770113d7aae1a49d4ee5b525279eadd3da77579416d2bbcaa6a66e1be808";
    private static final String LAYOUT_SHA = "8817af381b908f06e7afabf6a009a2907bcbd627130143c5776eb0b466c9e91d";
    private static final int[] STAGE = {1,1,1,1,2,2,2,3,3,3,4,4,4,5,5,5,5};
    private static final int[] MODE = {0,1,2,4,0,5,2,0,5,2,0,1,4,0,1,2,4};
    private static final int[] SPIN = {0,1,2,-2,0,0,-1,0,0,1,0,-1,2,0,-2,-1,2};
    private static final int[] AIR = {9560,5364,6963,1054,13117};
    // Render bounds include the static shell, rigid sweep and service trim; not used as a collision box.
    private static final float[][] BOUNDS = {{-24.5000000f,-2.5000000f,-48.5000000f,24.5000000f,15.7693377f,0.5000000f},{-30.5000000f,-2.5000000f,-54.5000000f,30.5000000f,19.2299995f,6.5000000f},{-37.5000000f,-2.5000000f,-54.5000000f,37.5000000f,27.5000000f,6.5000000f},{-37.5000000f,-2.5000000f,-59.5000000f,37.5000000f,35.5000000f,6.5000000f},{-37.5000000f,-2.5000000f,-59.5000000f,37.5000000f,50.5000000f,6.5000000f}}; 
    private static final MachineResidency.Asset<Model> ASSET = new MachineResidency.Asset<>(
            Model::new, next -> {}, 1,
            MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/" + NAME + ".png"), 6));
    private static final Map<CompressedFusionSeriesVisual, Motion> CLOCKS = new WeakHashMap<>();
    private static ShaderInstance program;
    private CompressedFusionSeriesRenderer() {}

    public static final class Registration{ public static void shaders(RegisterShadersEvent event){registerShader(event);} }
    private static RegisterShadersEvent lastRegistration;
    static void registerShader(RegisterShadersEvent event) {
        if(lastRegistration==event)return;lastRegistration=event;
        GTLEnhancedcore.LOGGER.info("CFR-02 shader registration");
        program = null;
        CLOCKS.clear();
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), TARGET,
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                for (String n : new String[]{"Phase","Turns","Load","EyeLocal","UpLocal","KeyLocal",
                        "LightRGB","Emission","OpticalSurface","ProjMat","ModelViewMat"}) {
                    if (loaded.getUniform(n) == null) {
                        GTLEnhancedcore.LOGGER.warn("CFR-02: missing uniform {}", n);
                        return;
                    }
                }
                program = loaded;
                ASSET.enable();
                GTLEnhancedcore.LOGGER.info("CFR-02 shader and asset enabled");
            });
        } catch (IOException | RuntimeException ex) {
            GTLEnhancedcore.LOGGER.error("CFR-02: shader unavailable; leaving hardware blocks intact", ex);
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
            if (!"CFR-02".equals(meta.get("schema").getAsString())
                    || !"CFR-02".equals(cells.get("schema").getAsString())
                    || !TARGET.toString().equals(meta.get("machine").getAsString())
                    || !TARGET.toString().equals(cells.get("machine").getAsString())
                    || !MESH_SHA.equals(meta.get("sha256").getAsString())
                    || !MESH_SHA.equals(cells.get("meshSHA").getAsString())
                    || !LAYOUT_SHA.equals(cells.get("layoutSHA").getAsString()))
                throw new IOException("CFR-02 metadata does not match the active shape");
            var groups = meta.getAsJsonArray("groups");
            if (groups.size() != STAGE.length) throw new IOException("Wrong CFR batch count");
            byte[] payload;
            try (var raw = resources.open(GTLEnhancedcore.id("models/formed/" + NAME + ".bin.gz"))) {
                payload = DirectSeriesMeshIntegrity.read(raw, 2_100_000, 7563406,
                        "2068e09f2190a793fe958372e1cc7f59c5deee6ee8c0c6977c3227c3a0fa9a0a");
            }
            int faces = 0;
            try (var in = PackedShm.open(new ByteArrayInputStream(payload))) {
                if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != meshes.length
                        || in.readUnsignedShort() != meshes.length || in.readUnsignedShort() != 0)
                    throw new IOException("Invalid CFR-02 SHM1 header");
                for (int i = 0; i < meshes.length; i++) {
                    resources.check();
                    var group = groups.get(i).getAsJsonObject();
                    meshes[i] = ShmMesh.read(in, resources);
                    int triangles = meshes[i].indexCount() / 3;
                    faces += triangles;
                    if (group.get("tier").getAsInt() != STAGE[i] || group.get("mode").getAsInt() != MODE[i]
                            || group.get("turns").getAsInt() != SPIN[i] || group.get("triangles").getAsInt() != triangles)
                        throw new IOException("CFR-02 batch mismatch " + i);
                }
                if (faces != 178264 || in.read() != -1) throw new IOException("Invalid CFR-02 trailer");
            }
            var tiers = cells.getAsJsonArray("stages");
            if (tiers.size() != AIR.length) throw new IOException("CFR-02 clearance count");
            var positions = new ArrayList<BlockPos>();
            var seen = new HashSet<BlockPos>();
            for (int i = 0; i < AIR.length; i++) {
                var extra = tiers.get(i).getAsJsonArray();
                if (extra.size() != AIR[i]) throw new IOException("CFR-02 clearance stage " + (i + 1));
                for (var item : extra) {
                    var p = item.getAsJsonArray();
                    if (p.size() != 3) throw new IOException("CFR-02 bad cell");
                    int x = p.get(0).getAsInt(), y = p.get(1).getAsInt(), z = p.get(2).getAsInt();
                    var offset = new BlockPos(x, y, z);
                    if (x < -37 || x > 37 || y < -2 || y > 50 || z < -59 || z > 6 || !seen.add(offset))
                        throw new IOException("CFR-02 out-of-envelope or duplicate cell");
                    positions.add(offset);
                }
                required[i] = positions.toArray(BlockPos[]::new);
            }
        }
    }

    /** No guessed north rotation: use the exact column/row/aisle directions used by BlockPattern. */
    private static DraconicModel.Placement placement(WorkableMultiblockMachine machine) {
        return com.gtl.enhancedcore.common.structure.Cfr02Contacts.placement(machine);
    }

    private static AABB bounds(DraconicModel.Placement site, int tier) {
        float[] d = BOUNDS[tier-1];
        var a = new Vector3f();
        var b = new Vector3f();
        site.basis().transformAab(new Vector3f(d[0],d[1],d[2]),
                new Vector3f(d[3],d[4],d[5]), a, b);
        return new AABB(a.x, a.y, a.z, b.x, b.y, b.z).move(site.center());
    }

    private static final class Motion {
        final DraconicModel.Placement site;
        final int tier;
        final BlockPos[] air;
        final BlockPos[] world;
        final BlockPos[] probes;
        final java.util.Set<BlockPos> needed = new HashSet<>();
        final BlockPos[] fringe;
        int cursor, outer; long full = Long.MIN_VALUE;
        boolean ready;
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
            java.util.Collections.addAll(needed,world);
            var edges=new HashSet<BlockPos>();
            for(var p:world)for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
                var q=p.offset(dx,dy,dz);if(!needed.contains(q))edges.add(q);
            }
            fringe=edges.toArray(BlockPos[]::new);
            int y=(int)Math.ceil(BOUNDS[tier-1][4]), r=(int)Math.ceil(BOUNDS[tier-1][3]);
            probes = new BlockPos[]{
                    BlockPos.of(site.pos(0, 3, 1)), BlockPos.of(site.pos(0, y, -24)),
                    BlockPos.of(site.pos(-r, 5, -24)), BlockPos.of(site.pos(r, 5, -24)),
                    BlockPos.of(site.pos(0, 5, -49)), BlockPos.of(site.pos(0, 5, -24)),
                    BlockPos.of(site.pos(0, 15, -24))};
        }

        boolean unobstructed(ClientLevel level, long tick) {
            if (tick == sample) return clear;
            if(ready && !clear && tick>=sample && tick-sample<10)return false;
            sample = tick;
            // The native server pattern is authoritative. First frame and failures check all
            // cells; while formed, amortise remote block/extended-shape probes across ticks.
            boolean fresh=!ready||!clear||tick<full;
            int n=fresh?world.length:Math.min(768,world.length);
            for(int i=0;i<n;i++){BlockPos q=world[cursor];if(++cursor==world.length)cursor=0;
                if(!level.hasChunkAt(q)||!level.getBlockState(q).isAir()){ready=true;full=tick;return clear=false;}}
            n=fresh?fringe.length:Math.min(384,fringe.length);
            for(int i=0;i<n;i++){BlockPos q=fringe[outer];if(++outer==fringe.length)outer=0;
                if(!level.hasChunkAt(q)){ready=true;full=tick;return clear=false;}
                var st=level.getBlockState(q);if(st.isAir())continue;var shape=st.getCollisionShape(level,q);if(shape.isEmpty())continue;
                var b=shape.bounds();if(b.minX>=0&&b.minY>=0&&b.minZ>=0&&b.maxX<=1&&b.maxY<=1&&b.maxZ<=1)continue;
                for(var piece:shape.toAabbs()){var ext=piece.move(q);
                    for(var t:BlockPos.betweenClosed((int)Math.floor(ext.minX),(int)Math.floor(ext.minY),(int)Math.floor(ext.minZ),
                        (int)Math.floor(Math.nextDown(ext.maxX)),(int)Math.floor(Math.nextDown(ext.maxY)),(int)Math.floor(Math.nextDown(ext.maxZ))))
                        if(needed.contains(t)){ready=true;full=tick;return clear=false;}}
            }
            ready=true;full=tick;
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

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            CLOCKS.clear();
        }
    }

    static void draw(RenderLevelStageEvent event, Matrix4f view, CompressedFusionSeriesVisual[] visible) {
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
                int tier = ((com.gtl.enhancedcore.common.machine.Cfr02Clock) visual).cfr02$tier();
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
                var rotor = ((com.gtl.enhancedcore.common.machine.Cfr02Clock)visual).cfr02$pose(tick, partial);
                motion.phase = rotor.turns(tick, partial);
                motion.load = effects ? rotor.load() : 0;
                render(pass, model, event, view, eye, sun, motion, day, effects);
            }
        }
    }

    public static boolean preparePreview(){return ASSET.preparePreview();}
    public static void configurePreview(com.lowdragmc.lowdraglib.gui.widget.SceneWidget scene, com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine m,int layer,int tier){
        if(scene==null || scene.getRenderer()==null)return;
        var rr=scene.getRenderer();var access=(com.gtl.enhancedcore.client.preview.FormedMachinePreview.SceneAccess)rr;
        if (!(m instanceof WorkableMultiblockMachine wm) || !(rr.world instanceof com.lowdragmc.lowdraglib.utils.TrackedDummyWorld)
            || layer!=-1 || tier<1 || tier>5 || !m.isFormed()){access.enhanced$setFormedModel(null,-1);access.enhanced$setTierFrame(null);return;}
        var site=placement(wm);var box=bounds(site,tier);var center=site.center();var basis=site.basis();
        access.enhanced$setFormedModel(()->{
            var model=ASSET.model();if(model==null||program==null)return;
            var frame=new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).translate((float)center.x,(float)center.y,(float)center.z).mul(basis);
            var eye=frame.invert(new Matrix4f()).getTranslation(new Vector3f());
            try(var pass=new GiantMachinePass()){
                pass.bind(program,ASSET.texture(0),com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix(),1);
                program.safeGetUniform("ModelViewMat").set(frame);program.safeGetUniform("EyeLocal").set(eye);
                program.safeGetUniform("UpLocal").set(0f,1f,0f);program.safeGetUniform("KeyLocal").set(.32f,.81f,-.49f);
                program.safeGetUniform("LightRGB").set(1f,1f,1f);
                program.safeGetUniform("Phase").set(0f);program.safeGetUniform("Load").set(0f);program.safeGetUniform("Emission").set(1f);
                for(int i=0;i<MODE.length;i++)if(STAGE[i]<=tier && MODE[i]<=1){program.safeGetUniform("Turns").set((float)SPIN[i]);program.apply();model.meshes[i].draw();}
            }
        },Math.max(0,(int)Math.ceil(m.getPos().getY()-box.minY)));
        access.enhanced$setTierFrame(box);com.gtl.enhancedcore.client.preview.FormedMachinePreview.refitTier(scene);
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
        for(int layer=0;layer<2;layer++){ if(layer==1){com.mojang.blaze3d.systems.RenderSystem.depthMask(false);com.mojang.blaze3d.systems.RenderSystem.enableBlend();com.mojang.blaze3d.platform.GlStateManager._blendFuncSeparate(org.lwjgl.opengl.GL11.GL_ONE,org.lwjgl.opengl.GL11.GL_ONE,org.lwjgl.opengl.GL11.GL_ZERO,org.lwjgl.opengl.GL11.GL_ONE);}
        try{ for (int i = 0; i < model.meshes.length; i++) {
            if((MODE[i]>1)!=(layer==1))continue;
            if (STAGE[i] > state.tier || (MODE[i] == 2 || MODE[i] == 4 || MODE[i] == 5) && (!effects || state.load <= .025)) continue;
            program.safeGetUniform("Turns").set((float)SPIN[i]);
            program.apply();
            model.meshes[i].draw();
        }}finally{if(layer==1){com.mojang.blaze3d.systems.RenderSystem.depthMask(true);com.mojang.blaze3d.systems.RenderSystem.disableBlend();}}}
    }
}


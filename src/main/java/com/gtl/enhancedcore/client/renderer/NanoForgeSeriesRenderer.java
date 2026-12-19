package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.NanoForgeSeriesPattern;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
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
import org.lwjgl.opengl.GL30;

/** Each zone is native-depth-tested and gated by its actual air cells; no world masking or added lighting. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class NanoForgeSeriesRenderer {
    private static final RelativeDirection[] AXES={RelativeDirection.LEFT,RelativeDirection.UP,RelativeDirection.FRONT};
    private static final List<MachineResidency.Asset<NanoForgeSeriesMesh>> ASSETS=IntStream.rangeClosed(1,4)
            .mapToObj(t -> new MachineResidency.Asset<NanoForgeSeriesMesh>(load -> new NanoForgeSeriesMesh(load,t),
                    ignored -> {},1,MachineTexture.Spec.atlas(GTLEnhancedcore.id(NanoForgeSeriesMesh.ATLAS)))).toList();
    private static ShaderInstance program;
    private NanoForgeSeriesRenderer() {}
    public record Layout(Vec3 center,Matrix4f basis,AABB bounds) {}
    private record Energy(float phase,float load,float pilot) {}

    @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
        program=null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id(NanoForgeSeriesMesh.NAME),
                    DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),shader -> {
                for (String u:new String[]{"ModelViewMat","ProjMat","SunVS","UpVS","AmbientRGB","DirectRGB","Cycle","Load","Stage","Pilot"})
                    if (shader.getUniform(u)==null) return;
                program=shader;
                for (var a:ASSETS) a.enable();
            });
        } catch (IOException | RuntimeException e) {
            GTLEnhancedcore.LOGGER.warn("NFS-H1 shader not available; retaining every block surface",e);
        }
    }

    private static DraconicModel.Placement placement(MultiblockControllerMachine n) {
        if (!(n instanceof NanoForgeSeriesMachine)) return null;
        var p=n.getPattern();
        if (p==null || !Arrays.equals(p.structureDir,AXES)) return null;
        var access=(BlockPatternAccessor)p;
        var c=access.enhanced$getCenterOffset();
        var g=access.gtlEnhancedcore$getBlockMatches();
        if (g.length != NanoForgeSeriesPattern.D || g[0].length != NanoForgeSeriesPattern.H
                || g[0][0].length != NanoForgeSeriesPattern.W || c[0] != NanoForgeSeriesPattern.X
                || c[1] != NanoForgeSeriesPattern.Y || c[2] != NanoForgeSeriesPattern.Z || !g[c[2]][c[1]][c[0]].isController)
            return null;
        return DraconicModel.Placement.ofPatternOrigin(n);
    }
    private static AABB bounds(DraconicModel.Placement place,Vector3f lo,Vector3f hi) {
        var a=new Vector3f();var b=new Vector3f();
        place.basis().transformAab(lo,hi,a,b);
        return new AABB(a.x,a.y,a.z,b.x,b.y,b.z).move(place.center());
    }
    // The matching tier's occupied block extents unioned with its signed mesh-clearance cells.
    // All four use the same native controller origin; a variant must not borrow the terminal box.
    private static final float[][] PREVIEW_EXTENTS = {
            {-15.5f,-12.5f,-1.5f,15.5f,16.5f,29.5f},
            {-24.5f,-14.5f,-1.5f,23.5f,21.5f,47.5f},
            {-32.5f,-35.5f,-11.5f,34.5f,37.5f,55.5f},
            {-49.5f,-80.5f,-27.5f,50.5f,76.5f,73.5f}
    };
    public static Layout layout(MultiblockControllerMachine n,int tier) {
        if (tier<1 || tier>PREVIEW_EXTENTS.length) return null;
        var p=placement(n);
        var box=PREVIEW_EXTENTS[tier-1];
        return p==null ? null : new Layout(p.center(),p.basis(),
                bounds(p,new Vector3f(box[0],box[1],box[2]),new Vector3f(box[3],box[4],box[5])));
    }

    static void world(RenderLevelStageEvent event,Matrix4f view,WorkableMultiblockMachine[] machines) {
        ClientLevel level=Minecraft.getInstance().level;
        if (level==null || program==null || machines.length==0 || !depth()) return;
        var mc=Minecraft.getInstance();
        float pt=mc.isPaused() ? 0 : Math.min(Math.max(event.getPartialTick(),0),Math.nextDown(1f));
        long tick=level.getGameTime();
        float clock=level.getTimeOfDay(pt)*(float)(2*Math.PI);
        float daylight=level.dimensionType().hasSkyLight() ? clamp(level.getSkyDarken(pt)) : 0;
        float weather=1f-.44f*level.getRainLevel(pt)-.19f*level.getThunderLevel(pt);
        var sun=view.transformDirection(new Vector3f(-(float)Math.sin(clock),(float)Math.cos(clock),-.32f)).normalize();
        var up=view.transformDirection(new Vector3f(0,1,0)).normalize();
        var modelView=new Matrix4f();
        var eye=event.getCamera().getPosition();
        boolean fx=GalaxyEffectSettings.quality()>0;
        try (var pass=new GiantMachinePass()) {
            for (var candidate:machines) {
                if (!(candidate instanceof NanoForgeSeriesMachine n) || n.getLevel()!=level
                        || n.getHolder().self().isRemoved() || IGTLRenderDisabled.isRenderDisabled(n)) continue;
                int tier=n.visualTier();
                if (tier<1 || tier>4) continue;
                var place=placement(n);
                if (place==null || !MachineView.visible(event,bounds(place,new Vector3f(-50,-81,-28),new Vector3f(51,77,74)))) continue;
                var asset=ASSETS.get(tier-1);var model=asset.model();
                if (model==null) continue;
                Energy e=clock(n,tick,pt,fx);
                GiantMachinePass.worldFrame(modelView,view,eye,place.origin(),place.basis());
                for (var zone:model.zones) {
                    var m=zone.mesh();
                    if (!MachineView.visible(event,bounds(place,m.min(),m.max())) || !clear(level,place,zone.air())) continue;
                    float sky=0,block=0;
                    for (var l:zone.lamps()) {
                        var p=BlockPos.of(place.pos(l.getX(),l.getY(),l.getZ()));
                        sky+=level.getBrightness(LightLayer.SKY,p);block+=level.getBrightness(LightLayer.BLOCK,p);
                    }
                    sky/=zone.lamps().length*15f;block/=zone.lamps().length*15f;
                    pass.bind(program,asset.texture(0),event.getProjectionMatrix(),1f);
                    setup(modelView,sun,up,sky*daylight,block,weather,e,tier);
                    m.draw();
                }
            }
        }
    }

    private static boolean clear(ClientLevel level,DraconicModel.Placement place,BlockPos[] air) {
        LevelChunk chunk=null;
        int cx=Integer.MAX_VALUE,cz=Integer.MAX_VALUE;
        var p=new BlockPos.MutableBlockPos();
        // Per render, not a stale timed cache: a newly placed decorative block must never intersect a fitting.
        for (var q:air) {
            long pos=place.pos(q.getX(),q.getY(),q.getZ());
            p.set(BlockPos.getX(pos),BlockPos.getY(pos),BlockPos.getZ(pos));
            if ((p.getX()>>4)!=cx || (p.getZ()>>4)!=cz) {
                cx=p.getX()>>4;cz=p.getZ()>>4;
                chunk=level.getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false);
                if (chunk==null) return false;
            }
            if (chunk==null || !chunk.getBlockState(p).isAir()) return false;
        }
        return true;
    }

    private static Energy clock(NanoForgeSeriesMachine n,long server,float dt,boolean fx) {
        float pilot=fx ? .78f+.22f*(float)Math.cos(((server%53)+dt)*(2*Math.PI/53d)) : 0f;
        long start=n.firstPaid(), last=n.lastPaid();
        var logic=n.getRecipeLogic();
        if (!fx || logic==null || !logic.isWorkingEnabled() || logic.isWaiting()
                || start==NanoForgeSeriesMachine.NEVER || last==NanoForgeSeriesMachine.NEVER
                || start>server+3 || last<start || last>server+3) return new Energy(0,0,pilot);
        float age=Math.max(0,server-start+dt);
        float recent=Math.max(0,server-last+dt);
        float load=clamp(.32f+age/6f)*(1f-clamp((recent-5f)/6f));
        float travel=(age/NanoForgeSeriesMachine.PERIOD)%1f;
        return new Energy(travel,load,pilot);
    }
    private static float clamp(float f) { return Math.max(0,Math.min(1,f)); }
    private static boolean depth() {
        if (GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)==0) return GL11.glGetInteger(GL11.GL_DEPTH_BITS)>0;
        return GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER,GL30.GL_DEPTH_ATTACHMENT,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE)!=GL11.GL_NONE;
    }
    private static void setup(Matrix4f frame,Vector3f sun,Vector3f up,float sky,float block,float weather,Energy motion,int stage) {
        program.safeGetUniform("ModelViewMat").set(frame);
        program.safeGetUniform("SunVS").set(sun);
        program.safeGetUniform("UpVS").set(up);
        program.safeGetUniform("AmbientRGB").set(.066f+Math.max(.64f*sky,.72f*block),
                .075f+Math.max(.69f*sky,.55f*block),.089f+Math.max(.75f*sky,.40f*block));
        program.safeGetUniform("DirectRGB").set(.98f*sky*weather,.92f*sky*weather,.85f*sky*weather);
        program.safeGetUniform("Cycle").set(motion.phase());
        program.safeGetUniform("Load").set(motion.load());
        program.safeGetUniform("Stage").set((float)stage);
        program.safeGetUniform("Pilot").set(motion.pilot());
        program.apply();
    }

    /** Draw only the selected cumulative tier. World graphics and the native ADD block filter are unchanged. */
    public static void preview(int tier,Matrix4f frame,Matrix4f basis,Matrix4f projection) {
        if (program==null || tier<1 || tier>ASSETS.size()) return;
        var a=ASSETS.get(tier-1);var m=a.model();if (m==null) return;
        var view=RenderSystem.getModelViewMatrix();
        try (var pass=new GiantMachinePass()) {
            pass.bind(program,a.texture(0),projection,1f);
            setup(frame,view.transformDirection(new Vector3f(.38f,.79f,-.52f)).normalize(),
                    view.transformDirection(new Vector3f(0,1,0)).normalize(),1,0,1,new Energy(0,0,.83f),tier);
            for (var z:m.zones) z.mesh().draw();
        }
    }
}

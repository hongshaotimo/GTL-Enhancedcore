package com.gtl.enhancedcore.client.renderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.Spc21Site;
import com.gtl.enhancedcore.common.structure.Spc21Clock;
import com.gtl.enhancedcore.common.structure.Spc21Pose;
import com.gtl.enhancedcore.common.structure.ShellImage;
import net.minecraft.core.BlockPos;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.LightLayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.*;
import java.io.IOException;
import java.util.Locale;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Spc21Renderer {
    private static final int N=Spc21Mesh.METALS;
    private static final MachineResidency.Asset<Spc21Mesh> ASSET=new MachineResidency.Asset<>(Spc21Mesh::new,m->{},2*N,maps());
    private static final boolean AUDIT=Boolean.getBoolean("gtl.enhancedcore.spc21VisualAudit");
    public record DrawReceipt(BlockPos controller,long tick,float partial,float authored,float mechanical,boolean shaderPack,
                              boolean materialPass,boolean detached,int opaque,int opticalTriangles,int transparent,int additive,int activeOptics,
                              float stage0,float stage1,float stage2,float stage3){}
    private static volatile DrawReceipt lastDraw;
    public static DrawReceipt lastDraw(){return lastDraw;}
    private static ShaderInstance s;
    private static int trackA,trackB,material,veil;
    private static MachineTexture.Spec[] maps(){
        var maps=new MachineTexture.Spec[2*N];
        for(int i=0;i<maps.length;i++){
            String mat=Spc21Mesh.MATERIALS[i%N].toLowerCase(Locale.ROOT)+(i>=N?"_orm":"");
            var file=GTLEnhancedcore.id("textures/formed/super_particle_collider/"+mat+".png");
            maps[i]=new MachineTexture.Spec(file,0,0,i<N?GL21.GL_SRGB8_ALPHA8:GL11.GL_RGBA8,8,false);
        }
        return maps;
    }
    @SubscribeEvent public static void register(RegisterShadersEvent e){
        s=null;try{e.registerShader(new ShaderInstance(e.getResourceProvider(),GTLEnhancedcore.id("super_particle_spc21"),DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),p->{
            trackA=GL20.glGetUniformLocation(p.getId(),"TrackA[0]");trackB=GL20.glGetUniformLocation(p.getId(),"TrackB[0]");
            material=GL20.glGetUniformLocation(p.getId(),"FieldColor[0]");veil=GL20.glGetUniformLocation(p.getId(),"FieldFilm[0]");
            if(trackA>=0&&trackB>=0&&material>=0&&veil>=0){s=p;ASSET.enable();}
            else GTLEnhancedcore.LOGGER.warn("SPC-2.1 optical tables are unavailable; retaining base blocks");
        });}
        catch(IOException|RuntimeException ex){GTLEnhancedcore.LOGGER.warn("SPC-2.1 renderer not available, leaving original SPC-2.1 blocks",ex);}
    }
    /** Client witness for native near-state or matching detached shell; STILL if no render lease. */
    public static ShellImage.Motion clientMotion(BlockPos controller){
        var level=Minecraft.getInstance().level;if(level==null)return ShellImage.Motion.STILL;
        for(var site:com.gtl.enhancedcore.common.structure.DraconicVolumes.of(level).spc21s())
            if(site.formed()&&site.machine.getPos().equals(controller))return site.motion();
        for(var image:ShellClient.images(ShellImage.Kind.FORGE))
            if(image.motion.phase()==Spc21Clock.SPC21&&image.shape.controller().equals(controller))return image.motion;
        return ShellImage.Motion.STILL;
    }
    static boolean remotePresent(){
        for(var image:ShellClient.images(ShellImage.Kind.FORGE))if(image.motion.phase()==Spc21Clock.SPC21)return true;
        return false;
    }
    static void world(RenderLevelStageEvent e,Matrix4f view,Spc21Site[] sites,float light) {
        var mc=Minecraft.getInstance();
        if(s==null||mc.level==null||!com.gtl.enhancedcore.common.structure.Spc21Collider.ready())return;
        var level=mc.level;var eye=e.getCamera().getPosition();long now=level.getGameTime();float pt=mc.isPaused()?0:e.getPartialTick();
        var sun=view.transformDirection(new Vector3f(-.3f,.83f,.41f)).normalize();
        float daylight=level.dimensionType().hasSkyLight()?level.getSkyDarken(pt):0;
        int quality=GalaxyEffectSettings.quality();
        try(var pass=new GiantMachinePass()){
            for(var site:sites){
                if(!site.formed()||site.machine.getHolder().self().isRemoved()||!MachineView.visible(e,site.bounds))continue;
                var mesh=ASSET.model();if(mesh==null)continue;
                pass.begin(s,e.getProjectionMatrix(),light);
                var frame=new Matrix4f();GiantMachinePass.worldFrame(frame,view,eye,site.site.origin(),site.site.basis());
                ShellClient.claim(site.machine.getPos());
                BlockPos origin=BlockPos.of(site.site.pos(0,56,66));
                if(level.getChunkSource().getChunkNow(origin.getX()>>4,origin.getZ()>>4)==null)origin=BlockPos.containing(eye);
                worldDraw(site.machine.getPos(),now,pt,false,mesh,frame,site.frame(now,pt),sun,daylight*level.getBrightness(LightLayer.SKY,origin)/15f,
                        level.getBrightness(LightLayer.BLOCK,origin)/15f,quality>0&&!site.motion().has(ShellImage.OFF));
            }
            for(var image:ShellClient.images(ShellImage.Kind.FORGE)){
                var m=image.motion;
                if(m.phase()!=Spc21Clock.SPC21||!Spc21Clock.valid(m.count())||!image.visible(e))continue;
                var mesh=ASSET.model();if(mesh==null)continue;
                pass.begin(s,e.getProjectionMatrix(),light);
                // The authored root may be outside our loaded chunks. Don't request it just for lighting.
                BlockPos lightPos=image.shape.origin().above(56);
                if(level.getChunkSource().getChunkNow(lightPos.getX()>>4,lightPos.getZ()>>4)==null)lightPos=BlockPos.containing(eye);
                var w=Spc21Clock.at(m,now,pt);
                worldDraw(image.shape.controller(),now,pt,true,mesh,image.frame(view,eye),w,sun,daylight*level.getBrightness(LightLayer.SKY,lightPos)/15f,
                        level.getBrightness(LightLayer.BLOCK,lightPos)/15f,image.quality()>0&&!m.has(ShellImage.OFF));
            }
        }
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    public static void preview(Matrix4f frame,Matrix4f basis,Matrix4f projection){
        if(s==null)return;var m=ASSET.model();if(m==null)return;try(var pass=new GiantMachinePass()){
            pass.begin(s,projection,1f);draw(m,frame,Spc21Clock.STILL,new Vector3f(-.3f,.83f,.41f).normalize(),1f,0,false);
        }
    }
    private static void worldDraw(BlockPos controller,long now,float pt,boolean detached,Spc21Mesh mesh,Matrix4f frame,
                                  Spc21Clock.Frame w,Vector3f sun,float sky,float block,boolean fx){
        int triangles=draw(mesh,frame,w,sun,sky,block,fx);
        if(AUDIT){
            var pickup=mesh.optics.key(Spc21Optics.PICKUP);boolean drew=triangles>0;
            lastDraw=new DrawReceipt(controller.immutable(),now,pt,w.authored(),w.mechanical(),MachineShaders.shaderPack(),
                    GiantMachinePass.writingMaterials(),detached,mesh.solids.size(),triangles,drew?mesh.optics.transparentTriangles:0,drew?mesh.optics.additiveTriangles:0,drew?mesh.optics.activeMask:0,
                    drew?pickup[0]:0,drew?pickup[1]:0,drew?pickup[2]:0,drew?pickup[3]:0);
        }
    }
    private static int draw(Spc21Mesh mesh,Matrix4f frame,Spc21Clock.Frame w,Vector3f sun,float sky,float block,boolean fx){
        s.safeGetUniform("SunVS").set(sun);s.safeGetUniform("LightEnv").set(sky,block,0f);
        s.safeGetUniform("Morph").set(0);
        RenderSystem.disableBlend();RenderSystem.depthMask(true);
        int previous=GL11.glGetInteger(GL11.GL_FRONT_FACE);
        boolean mirrored=frame.determinant3x3()<0f;
        GL11.glFrontFace(mirrored?GL11.GL_CW:GL11.GL_CCW);
        try{
            int group=-1;
            for(var range:mesh.solids){
                if(range.group()!=group){
                    group=range.group();
                    s.safeGetUniform("ModelViewMat").set(group==0?frame:Spc21Pose.append(new Matrix4f(frame),group,w));
                }
                int m=range.material();
                float[] c=mesh.colors[m];s.safeGetUniform("Mode").set(m<N?0:1);
                s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);
                s.setSampler("BaseMap",ASSET.texture(m<N?m:0));s.setSampler("OrmMap",ASSET.texture(m<N?m+N:N));
                s.apply();
                range.mesh().riftRange(range.first(),range.count());
            }
            if(!fx||!w.enabled()||w.optics()<.0001f)return 0;
            var optic=mesh.optics;
            optic.sample(mesh,w);if(optic.activeMask==0)return 0;
            optic.sortRaster(frame);if(optic.sortedTriangles==0)return 0;
            s.safeGetUniform("ModelViewMat").set(frame);
            s.safeGetUniform("Morph").set(1);s.safeGetUniform("Mode").set(2);
            s.safeGetUniform("Strength").set(w.optics());
            s.apply();
            RenderSystem.enableBlend();RenderSystem.depthMask(false);
            // A=0 rays remain purely additive; translucent surfaces use their authored coverage.
            // A single ordered store prevents any material batch or shock layer from overriding depth.
            RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
            optic.submit(trackA,trackB,material,veil);
            return optic.sortedTriangles;
        }finally{
            RenderSystem.disableBlend();RenderSystem.depthMask(true);
            GL11.glFrontFace(previous);
        }
    }
}

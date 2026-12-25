package com.gtl.enhancedcore.client.renderer;
import com.gregtechceu.gtceu.api.machine.multiblock.*;import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.GTLEnhancedcore;import com.gtl.enhancedcore.common.structure.*;import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.mojang.blaze3d.platform.GlStateManager;import com.mojang.blaze3d.vertex.DefaultVertexFormat;import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;import java.util.stream.*;import java.io.IOException;import net.minecraft.client.Minecraft;import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;import net.minecraft.world.phys.*;import net.minecraft.world.level.LightLayer;import net.minecraftforge.api.distmarker.Dist;import net.minecraftforge.client.event.*;import net.minecraftforge.eventbus.api.SubscribeEvent;import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;import org.joml.Matrix4f;import org.joml.Vector3f;import org.lwjgl.opengl.GL11;
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class NanoForgeSeriesRenderer{
 private static final RelativeDirection[] AXES={RelativeDirection.LEFT,RelativeDirection.UP,RelativeDirection.FRONT};
 public record Layout(Vec3 center,Matrix4f basis,AABB bounds){}
 private static final MachineResidency.Asset<Boolean> PALETTE=new MachineResidency.Asset<>(u->Boolean.TRUE,v->{},24,maps());
 private static final List<MachineResidency.Asset<NanoForgeSeriesMesh>> STAGES=IntStream.rangeClosed(1,4).mapToObj(t->new MachineResidency.Asset<NanoForgeSeriesMesh>(u->new NanoForgeSeriesMesh(u,t),v->{},1,MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/nano_forge_series/grain.png"),8))).toList();
 private static ShaderInstance program;
 static MachineTexture.Spec[] maps(){var s=new MachineTexture.Spec[24];for(int i=0;i<12;i++){String base="textures/formed/nano_forge_series/"+NanoForgeSeriesMesh.METALS[i].toLowerCase(Locale.ROOT);
  s[2*i]=MachineTexture.Spec.mip(GTLEnhancedcore.id(base+".png"),9);s[2*i+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(base+"_orm.png"),9);}return s;}
 @SubscribeEvent public static void shaders(RegisterShadersEvent e){program=null;try{e.registerShader(new ShaderInstance(e.getResourceProvider(),GTLEnhancedcore.id("nano_forge_series"),DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),p->{
  for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Weights0","Weights1","OpticalSurface"})if(p.getUniform(u)==null)return;program=p;PALETTE.enable();for(var a:STAGES)a.enable();});}
 catch(IOException|RuntimeException ex){GTLEnhancedcore.LOGGER.warn("NFS-1 shader unavailable; retaining blocks",ex);}}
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
        return com.gtl.enhancedcore.common.structure.Nfs1Contacts.placement(n,n.getFrontFacing(),n.getUpwardsFacing(),n.isFlipped());
    }
    private static AABB bounds(DraconicModel.Placement place,Vector3f lo,Vector3f hi) {
        var a=new Vector3f();var b=new Vector3f();
        place.basis().transformAab(lo,hi,a,b);
        return new AABB(a.x,a.y,a.z,b.x,b.y,b.z).move(place.center());
    }

 private static final float[][] EX={{-10.5000000f,-16.5000000f,-11.5000000f,10.5000000f,16.5000000f,26.5000000f},{-29.5000000f,-16.5000000f,-11.5000000f,29.5000000f,16.5000000f,26.5000000f},{-29.5000000f,-41.5000000f,-11.5000000f,29.5000000f,41.5000000f,26.5000000f},{-40.5000000f,-68.5000000f,-43.5000000f,40.5000000f,68.5000000f,33.5000000f}};
 public static Layout layout(MultiblockControllerMachine m,int tier){if(tier<1||tier>4)return null; var p=placement(m);if(p==null)return null;var a=EX[tier-1];
 return new Layout(p.center(),p.basis(),bounds(p,new Vector3f(a[0],a[1],a[2]),new Vector3f(a[3],a[4],a[5])));}
 static void world(RenderLevelStageEvent e,Matrix4f view,WorkableMultiblockMachine[] machines){
 var mc=Minecraft.getInstance();var level=mc.level;if(level==null||program==null)return;float dt=mc.isPaused()?0:Math.min(Math.max(e.getPartialTick(),0),Math.nextDown(1f));
 try(var pass=new GiantMachinePass()){for(var w:machines){if(!(w instanceof NanoForgeSeriesMachine n)||n.getLevel()!=level||!n.isFormed()||n.getHolder().self().isRemoved()||IGTLRenderDisabled.isRenderDisabled(n))continue;
 int tier=n.visualTier();var l=layout(n,tier);if(l==null||!MachineView.visible(e,l.bounds))continue;
 long t=level.getGameTime();float f=Nfs1Motion.frame(n,t,dt),gain=Nfs1Motion.gain(n,t,dt);var mv=new Matrix4f();var p=l.center;GiantMachinePass.worldFrame(mv,view,e.getCamera().getPosition(),p.x,p.y,p.z,l.basis);
 var at=BlockPos.containing(l.center);float sky=level.getBrightness(LightLayer.SKY,at)/15f,bl=level.getBrightness(LightLayer.BLOCK,at)/15f;
 float day=level.dimensionType().hasSkyLight()?level.getSkyDarken(dt):0f;float light=.16f+.84f*Math.max(bl,sky*day);
 var m=STAGES.get(tier-1).model();if(m==null)continue;float[] zoneLight=new float[m.lamps.length];var pl=placement(n);
 for(int j=0;j<zoneLight.length;j++){var pt=m.lamps[j];var cell=BlockPos.of(pl.pos(pt[0],pt[1],pt[2]));zoneLight[j]=level.hasChunkAt(cell)?.16f+.84f*Math.max(level.getBrightness(LightLayer.BLOCK,cell)/15f,day*level.getBrightness(LightLayer.SKY,cell)/15f):light;}
 draw(pass,tier,mv,e.getProjectionMatrix(),light,zoneLight,f,GalaxyEffectSettings.quality()>0?gain:0f);}}}
 public static void preview(int tier,Matrix4f mv,Matrix4f basis,Matrix4f projection){if(tier<1||tier>4||program==null)return;try(var pass=new Nfs1PreviewPass(program)){draw(null,tier,mv,projection,1,null,0,0);}}
 static boolean draw(GiantMachinePass pass,int tier,Matrix4f mv,Matrix4f proj,float light,float[] zoneLight,float frame,float gain){var p=program;if(p==null)return false;
 var m=STAGES.get(tier-1).model();var maps=PALETTE.model();if(m==null||maps==null)return false;
 if(pass!=null)pass.begin(p,proj,light);else{p.safeGetUniform("Exposure").set(light);GlStateManager._glUseProgram(p.getId());}p.setSampler("GrainMap",STAGES.get(tier-1).texture(0));p.safeGetUniform("Light").set(light);p.safeGetUniform("ProjMat").set(proj);p.safeGetUniform("OpticalSurface").set(pass!=null&&GiantMachinePass.writingMaterials()?2f:1f);
 for(int i=0;i<m.groupIndex.length;i++){int g=m.groupIndex[i];m.pose[i].set(mv).translate(Nfs1Motion.slide(g,frame),0,0).rotateY(Nfs1Motion.angle(g,frame));}
 int prior=-1;for(var s:m.solids){int mat=s.mat();if(s.group()!=prior){prior=s.group();p.safeGetUniform("Light").set(zoneLight==null?light:zoneLight[prior]);p.safeGetUniform("ModelViewMat").set(m.pose[prior]);}
 if(mat<12){p.setSampler("BaseMap",PALETTE.texture(mat*2));p.setSampler("OrmMap",PALETTE.texture(mat*2+1));p.safeGetUniform("Mode").set(0);}
 else p.safeGetUniform("Mode").set(1);var c=m.colors[mat];p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);p.apply();s.mesh().riftRange(s.first(),s.count());}
 if(gain<=.00001f)return true;int[] keys=NanoForgeSeriesMesh.KEYS;int i=0;while(i<14&&frame>=keys[i+1])i++;int page=i/5;float u=(frame-keys[i])/(keys[i+1]-keys[i]);float[] weights=new float[6];weights[i%5]=1-u;weights[i%5+1]=u;
 p.safeGetUniform("ModelViewMat").set(mv);p.safeGetUniform("Weights0").set(weights[0],weights[1],weights[2],weights[3]);p.safeGetUniform("Weights1").set(weights[4],weights[5],0f);
 p.safeGetUniform("Mode").set(5);RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
 try{for(var s:m.fields){if(s.segment()!=page)continue;var c=m.colors[s.mat()];p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]*gain);p.apply();s.mesh().aepRange(0,s.mesh().indexCount());}}finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
 return true;}
 private NanoForgeSeriesRenderer(){}
}

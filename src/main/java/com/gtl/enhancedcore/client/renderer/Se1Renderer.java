package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.system.MemoryStack;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Se1Renderer {
    private static final MachineResidency.Asset<Se1Mesh> ASSET=new MachineResidency.Asset<>(Se1Mesh::new,
        m->{},27,maps());
    private static ShaderInstance program;
    private Se1Renderer(){}
    private static MachineTexture.Spec[] maps(){var a=new MachineTexture.Spec[27];for(int k=0;k<27;k++){var n=k==26?"grain":Se1Mesh.MAT[k/2].toLowerCase(Locale.ROOT)+(k%2==0?"":"_orm");a[k]=MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/formed/space_elevator/"+n+".png"),9);}return a;}
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("space_elevator_se1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("SE-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("SE-1 shader unavailable; retaining block structure",e);}
    }
    public record Stats(int segments,int rigid,int fields,int firstSection,int lastSection,long serial){}private static long count;private static volatile Stats last;
    public static Stats lastSubmission(){return last;}
    public static boolean owns(net.minecraft.world.level.block.entity.BlockEntity holder){
      if(program==null || !ASSET.complete() || holder.getLevel()==null)return false;
      if(!(com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(holder.getLevel(),holder.getBlockPos()) instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine m) || !m.isFormed() || !com.gtl.enhancedcore.common.se.Se1Site.matches(m))return false;
      for(var s:com.gtl.enhancedcore.common.se.Se1Site.images(m.getLevel()))if(s.controller().equals(m.getPos()))return true;
      return m.getLevel() instanceof com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
    }
    static double axis(double v,double d,double f,int a,int b,int c){return a*v+b*d+c*f;}
    static boolean visible(net.minecraftforge.client.event.RenderLevelStageEvent e,com.gtl.enhancedcore.common.structure.DraconicModel.Placement p,net.minecraft.world.phys.AABB box){
      if(e==null)return box.minY<128; // station preview only, retain its natural camera framing
      var o=p.center();var a=p.x();var b=p.y();var c=p.z();
      double x=o.x+axis(box.minX,box.minY,box.minZ,a.getX(),b.getX(),c.getX()),y=o.y+axis(box.minX,box.minY,box.minZ,a.getY(),b.getY(),c.getY()),z=o.z+axis(box.minX,box.minY,box.minZ,a.getZ(),b.getZ(),c.getZ());
      double X=o.x+axis(box.maxX,box.maxY,box.maxZ,a.getX(),b.getX(),c.getX()),Y=o.y+axis(box.maxX,box.maxY,box.maxZ,a.getY(),b.getY(),c.getY()),Z=o.z+axis(box.maxX,box.maxY,box.maxZ,a.getZ(),b.getZ(),c.getZ());
      return e.getFrustum().isVisible(new net.minecraft.world.phys.AABB(x,y,z,X,Y,Z));
    }
    static void solid(ShaderInstance s,Se1Mesh mesh,int g,Se1Mesh.Draw[] rs,boolean fx){for(var r:rs){int k=r.mat();if(k<13){s.safeGetUniform("Mode").set(0);s.setSampler("BaseMap",ASSET.sampler(2*k));s.setSampler("OrmMap",ASSET.sampler(2*k+1));}else{s.safeGetUniform("Mode").set(1);float[] rgba=mesh.color[k];s.safeGetUniform("Emission").set(rgba[0],rgba[1],rgba[2],fx?rgba[3]:.38f);}s.apply();mesh.solids[g].riftRange(r.first(),r.count());}}
    static void field(ShaderInstance s,Se1Mesh m,int g,int mat,float strength){float[] v=m.weights[g],c=m.color[mat];s.safeGetUniform("Weights0").set(v[0],v[1],v[2],v[3]);s.safeGetUniform("Weights1").set(v[4],v[5],0f);s.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]*strength);s.apply();}
    static boolean draw(GiantMachinePass pass,Matrix4f model,Matrix4f projection,float light,com.gtl.enhancedcore.common.se.Se1Clock cl,long now,float pt,boolean fx,net.minecraftforge.client.event.RenderLevelStageEvent ev,com.gtl.enhancedcore.common.structure.DraconicModel.Placement p){
        var s=program;if(s==null)return false;var m=ASSET.model();if(m==null)return false;float frame=cl.frame(now,pt);m.sample(frame);
        var delta=com.gtl.enhancedcore.common.structure.Se1Pose.at(frame);int drawn=0,rigid=0,fields=0,firstSection=128,lastSection=-1;
        pass.begin(s,projection,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();RenderSystem.depthMask(true);RenderSystem.disableBlend();
        s.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));s.safeGetUniform("ProjMat").set(projection);
        s.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);s.setSampler("GrainMap",ASSET.sampler(26));s.safeGetUniform("ModelViewMat").set(model);
        double h=ev==null?64:ev.getCamera().getPosition().subtract(p.center()).dot(new net.minecraft.world.phys.Vec3(p.y().getX(),p.y().getY(),p.y().getZ()));
        double chunks=Math.max(64,net.minecraft.client.Minecraft.getInstance().options.getEffectiveRenderDistance()*16.),far=projection.m32()/((double)projection.m22()+1.);
        if(!Double.isFinite(far)||far<=0||far>32768)far=chunks+96;double sx=1./Math.max(.25,Math.abs(projection.m00())),sy=1./Math.max(.25,Math.abs(projection.m11()));
        double radius=ev==null?128:Math.min(32768,Math.max(far,chunks)*Math.sqrt(1+sx*sx+sy*sy)+4);
        for(int section=0;section<m.chunks.length;section++){var k=m.chunks[section][0];if(k!=null&&k.box().minY<=h+radius&&k.box().maxY>=h-radius&&visible(ev,p,k.box())){solid(s,m,0,k.ranges(),fx);drawn++;firstSection=Math.min(firstSection,section);lastSection=Math.max(lastSection,section);}}
        for(int g=1;g<4;g++){float x=g<3?delta[g-1]:0,y=g==3?delta[2]:0;var b=m.bounds[g].move(x,y,0);if(!visible(ev,p,b))continue;
          s.safeGetUniform("ModelViewMat").set(new Matrix4f(model).translate(x,y,0));solid(s,m,g,m.groups[g],fx);rigid++;}
        if(fx&&cl.state()!=0){
         try{RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
          s.safeGetUniform("ModelViewMat").set(model);s.safeGetUniform("Mode").set(5);
          for(int g=0;g<2;g++){float a=m.weights[g][1];if(a<=.0001||!visible(ev,p,m.bounds[3].inflate(8).move(0,delta[2],0)))continue;field(s,m,g,g==0?17:16,a);m.effects[g].aepRange(0,m.effects[g].indexCount());fields++;}
          float amount=0;for(float w:m.weights[2])amount=Math.max(amount,w);
          if(amount>.0001f){field(s,m,2,18,amount);for(var seg:m.chunks){var b=seg[1];if(b!=null&&b.box().minY<=h+radius&&b.box().maxY>=h-radius&&visible(ev,p,b.box()))for(var r:b.ranges()){m.effects[2].aepRange(r.first(),r.count());fields++;}}}
         }finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
        }if(ev!=null)last=new Stats(drawn,rigid,fields,firstSection,lastSection,++count);return true;
    }
}
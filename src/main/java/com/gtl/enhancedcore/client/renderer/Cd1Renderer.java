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
public final class Cd1Renderer {
    private static final MachineResidency.Asset<Cd1Mesh> ASSET=new MachineResidency.Asset<>(Cd1Mesh::new,
        m->{},25,maps());
    private static ShaderInstance program;
    private Cd1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[25];var dir="textures/formed/chemical_distort/";
        for(int i=0;i<12;i++){String metal=Cd1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[24]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("chemical_distort_cd1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","Weights2","Weights3","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("CD-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("CD-1 shader unavailable; retaining block structure",e);}
    }

    /** Render solid geometry first; authoring film is sorted after depth-writing metal and lot surfaces. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,com.gtl.enhancedcore.common.cd.Cd1Clock st,long tick,float partFrame,boolean fx){
      var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick,partFrame,fx);
      pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
      RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);
      p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);p.setSampler("GrainMap",ASSET.texture(24));
      for(int v=0;v<1;v++){int prev=-1;for(var part:m.solids){int g=part.group();
        if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[v][g]);}int mat=part.mat();if(mat==26)continue;if(mat<12){maps(p,mat);p.safeGetUniform("Mode").set(0);}
        else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}p.apply();part.mesh().riftRange(part.first(),part.count());}}
      for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[0][g]||mat==27||mat==36)continue;field(p,m,0,part);if(mat<12){maps(p,mat);p.safeGetUniform("Mode").set(4);}else{emission(p,m.colors[mat]);p.safeGetUniform("Mode").set(mat<26?2:7);}p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
      RenderSystem.depthMask(false);RenderSystem.enableBlend();
      try{
        m.sortFilm();p.safeGetUniform("Mode").set(3);GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
        try(var stack=MemoryStack.stackPush()){var counts=stack.mallocInt(256);var offsets=stack.mallocPointer(256);int nf=m.sheets.size();
          for(int cur=0;cur<m.nsorted;){int code=(int)m.sorted[cur],view=code/nf;var sh=m.sheets.get(code%nf);int ix=sh.part();if(ix<0){var win=m.solids.get(~ix);p.safeGetUniform("Mode").set(6);p.safeGetUniform("ModelViewMat").set(m.pose[view][win.group()]);emission(p,m.colors[win.mat()]);p.apply();win.mesh().riftRange(0,0);int n=0;while(cur<m.nsorted&&n<256){code=(int)m.sorted[cur];sh=m.sheets.get(code%nf);if(code/nf!=view||sh.part()!=ix)break;counts.put(n,3);offsets.put(n,4L*sh.first());n++;cur++;}counts.limit(n);offsets.limit(n);GL14.glMultiDrawElements(GL11.GL_TRIANGLES,counts,GL11.GL_UNSIGNED_INT,offsets);counts.clear();offsets.clear();continue;}p.safeGetUniform("Mode").set(3);var part=m.fields.get(ix);
           field(p,m,view,part);emission(p,m.colors[part.mat()]);p.apply();if(!m.layout[ix]){part.mesh().aepRange(0,0);m.layout[ix]=true;}
           GlStateManager._glBindVertexArray(part.mesh().vao());int n=0;
           while(cur<m.nsorted&&n<256){code=(int)m.sorted[cur];sh=m.sheets.get(code%nf);if(code/nf!=view||sh.part()!=ix)break;
             counts.put(n,3);offsets.put(n,4L*sh.first());n++;cur++;}
           counts.limit(n);offsets.limit(n);GL14.glMultiDrawElements(GL11.GL_TRIANGLES,counts,GL11.GL_UNSIGNED_INT,offsets);counts.clear();offsets.clear();}
        }
      }finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
      return true;
    }
    static void maps(ShaderInstance p,int mat){p.setSampler("BaseMap",ASSET.texture(mat*2));p.setSampler("OrmMap",ASSET.texture(mat*2+1));}
    static void field(ShaderInstance p,Cd1Mesh m,int view,Cd1Mesh.Field part){int g=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[view][m.parent(g)]);var w=m.weights[view][g];p.safeGetUniform("Weights0").set(w[0],w[1],w[2],w[3]);p.safeGetUniform("Weights1").set(w[4],w[5],w[6],w[7]);p.safeGetUniform("Weights2").set(w[8],w[9],w[10],w[11]);p.safeGetUniform("Weights3").set(w[12],w[13]);}
    static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

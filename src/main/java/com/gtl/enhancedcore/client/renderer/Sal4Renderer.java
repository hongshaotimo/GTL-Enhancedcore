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
public final class Sal4Renderer {
    private static final MachineResidency.Asset<Sal4Mesh> ASSET=new MachineResidency.Asset<>(Sal4Mesh::new,
        m->{},23,maps());
    private static ShaderInstance program;
    private Sal4Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[23];var dir="textures/formed/suprachronal_assembly_line/";
        for(int i=0;i<11;i++){String metal=Sal4Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        specs[22]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+"grain.png"),9);return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("suprachronal_assembly_line_sal4"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("SAL-4 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("SAL-4 shader unavailable; retaining block structure",e);}
    }

    /** Render solid geometry first; authoring film is sorted after depth-writing metal and lot surfaces. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,com.gtl.enhancedcore.common.sal.Sal4Site.State st,double tick,boolean fx){
      var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick);
      pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
      RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);
      p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);p.setSampler("GrainMap",ASSET.texture(22));
      for(int v=0;v<3;v++){int prev=-1;for(var part:m.solids){int g=part.group();if(!m.solidOn[v][g])continue;
        if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[v][g]);}int mat=part.mat();if(mat<11){maps(p,mat);p.safeGetUniform("Mode").set(0);}
        else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}p.apply();part.mesh().riftRange(part.first(),part.count());}}
      if(!fx)return true;
      // Solid workpieces are physical-looking process geometry: depth test+write, 11 real PBR materials, no collision.
      for(var part:m.fields){int g=part.group(),mat=part.mat();if(g<2||g>=10||!m.visible[0][g]||mat>=18)continue;
        field(p,m,0,part);if(mat<11){maps(p,mat);p.safeGetUniform("Mode").set(4);}else{emission(p,m.colors[mat]);p.safeGetUniform("Mode").set(2);}
        p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
      // Nonphysical hot lines have zero coverage, no depth writes and are occluded by both body and lots.
      RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
      try{
        p.safeGetUniform("Mode").set(5);
        for(int v=0;v<3;v++)for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[v][g]||g>=2&&g<10||mat<11||mat>=18)continue;
           field(p,m,v,part);emission(p,m.colors[mat]);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
        m.sortFilm();p.safeGetUniform("Mode").set(3);GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
        try(var stack=MemoryStack.stackPush()){var counts=stack.mallocInt(256);var offsets=stack.mallocPointer(256);int nf=m.sheets.size();
          for(int cur=0;cur<m.nsorted;){int code=(int)m.sorted[cur],view=code/nf;var sh=m.sheets.get(code%nf);int ix=sh.part();var part=m.fields.get(ix);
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
    static void field(ShaderInstance p,Sal4Mesh m,int view,Sal4Mesh.Field part){int g=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[view][m.parent(g)]);var w=m.weights[view][g];int[] c=part.ch();int n=c.length;
     p.safeGetUniform("Weights0").set(n>0?w[c[0]]:0,n>1?w[c[1]]:0,n>2?w[c[2]]:0,n>3?w[c[3]]:0);p.safeGetUniform("Weights1").set(n>4?w[c[4]]:0,n>5?w[c[5]]:0,0f);}
    static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

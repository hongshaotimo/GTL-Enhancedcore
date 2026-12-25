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
public final class Hfbr1Renderer {
    private static final MachineResidency.Asset<Hfbr1Mesh> ASSET=new MachineResidency.Asset<>(Hfbr1Mesh::new,
        m->{},22,maps());
    private static final String[] FLOW_NAMES={"Flow0","Flow1","Flow2","Flow3","Flow4","Flow5","Flow6"};
    private static ShaderInstance program;
    private static final float[][] TINT={{0.102f,0.097f,0.086f},{0.102f,0.097f,0.086f},{0f,0f,0f},{0f,0f,0f},{0f,0f,0f},{0f,0f,0f},{0.08f,0.2f,0.19f},{0.163f,0.128f,0.064f},{0.163f,0.128f,0.064f},{0f,0f,0f},{0f,0f,0f}};
    private Hfbr1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[22];var dir="textures/formed/high_flux_breeder_reactor/";
        for(int i=0;i<11;i++){String metal=Hfbr1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("high_flux_breeder_reactor_hfbr1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("HFBR-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("HFBR-1 shader unavailable; retaining block structure",e);}
    }

    /** Render solid geometry first; authoring film is sorted after depth-writing metal and lot surfaces. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,com.gtl.enhancedcore.common.hfbr.Hfbr1Clock st,long tick,float partFrame,boolean fx){
      var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick,partFrame,fx);
      pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
      RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);
      p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
      for(int v=0;v<1;v++){int prev=-1;for(var part:m.solids){int g=part.group();
        if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[v][g]);}int mat=part.mat();if(mat<11){maps(p,mat);var tint=TINT[mat];p.safeGetUniform("Emission").set(tint[0],tint[1],tint[2],0f);p.safeGetUniform("Mode").set(0);}
        else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}p.apply();part.mesh().riftRange(part.first(),part.count());}}
      for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[0][g]||mat>=11)continue;field(p,m,0,part);maps(p,mat);p.safeGetUniform("Mode").set(4);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
      // White/blue cores and line emitters are authored opaque surfaces; they participate in scene depth just like the emissive head caps.
      for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[0][g]||mat<11||mat>=15)continue;field(p,m,0,part);p.safeGetUniform("Mode").set(6);emission(p,m.colors[mat]);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
      RenderSystem.depthMask(false);RenderSystem.enableBlend();
      try{
        m.sortFilm();p.safeGetUniform("Mode").set(3);GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
        if(m.nsorted>0){p.safeGetUniform("ModelViewMat").set(m.pose[0][0]);for(int g=0;g<7;g++){float[] w=m.weights[0][g];p.safeGetUniform(FLOW_NAMES[g]).set(w[0],w[1],w[2],w[3]);}
         for(int g=0;g<2;g++){float[] c=m.colors[g+15];p.safeGetUniform(g==0?"IonTint":"MistTint").set(c[0],c[1],c[2],c[3]);}
         p.apply();m.film.aepRange(0,0);
         try(var stack=MemoryStack.stackPush()){var counts=stack.mallocInt(1024);var offsets=stack.mallocPointer(1024);
         for(int i=0;i<m.nsorted;){int n=Math.min(1024,m.nsorted-i);for(int j=0;j<n;j++){counts.put(j,3);offsets.put(j,4L*m.sheets.get((int)m.sorted[i++]).first());}
          counts.limit(n);offsets.limit(n);GL14.glMultiDrawElements(GL11.GL_TRIANGLES,counts,GL11.GL_UNSIGNED_INT,offsets);counts.clear();offsets.clear();}}}
      }finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
      return true;
    }
    static void maps(ShaderInstance p,int mat){p.setSampler("BaseMap",ASSET.texture(mat*2));p.setSampler("OrmMap",ASSET.texture(mat*2+1));}
    static void field(ShaderInstance p,Hfbr1Mesh m,int view,Hfbr1Mesh.Field part){int g=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[view][m.parent(g)]);var w=m.weights[view][g];int[] c=part.ch();int n=c.length;
     p.safeGetUniform("Weights0").set(n>0?w[c[0]]:0,n>1?w[c[1]]:0,n>2?w[c[2]]:0,n>3?w[c[3]]:0);p.safeGetUniform("Weights1").set(n>4?w[c[4]]:0,n>5?w[c[5]]:0,0f);}
    static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

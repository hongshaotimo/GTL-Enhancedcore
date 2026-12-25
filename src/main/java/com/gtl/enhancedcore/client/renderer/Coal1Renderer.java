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
public final class Coal1Renderer {
    private static final MachineResidency.Asset<Coal1Mesh> ASSET=new MachineResidency.Asset<>(Coal1Mesh::new,
        m->{},24,maps());
    private static ShaderInstance program;
    private Coal1Renderer(){}
    private static MachineTexture.Spec[] maps(){
        var specs=new MachineTexture.Spec[24];var dir="textures/formed/component_assembly_line/";
        for(int i=0;i<12;i++){String metal=Coal1Mesh.METALS[i].toLowerCase(Locale.ROOT);
            specs[i*2]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+".png"),9);
            specs[i*2+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(dir+metal+"_orm.png"),9);}
        return specs;
    }
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("component_assembly_line_coal1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","Emission","Weights0","Weights1","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("COAL-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("COAL-1 shader unavailable; retaining block structure",e);}
    }

    /** Render solid geometry first; authoring film is sorted after depth-writing metal and lot surfaces. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,com.gtl.enhancedcore.common.coal.Coal1Clock st,long tick,float partFrame,boolean fx){
      var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick,partFrame,fx);
      pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
      RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);
      p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
      for(int v=0;v<1;v++){int prev=-1;for(var part:m.solids){int g=part.group();
        if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[v][g]);}int mat=part.mat();if(mat<12){maps(p,mat);p.safeGetUniform("Mode").set(0);}
        else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}p.apply();part.mesh().riftRange(part.first(),part.count());}}
      for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[0][g]||mat>=12)continue;field(p,m,0,part);maps(p,mat);p.safeGetUniform("Mode").set(4);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
      RenderSystem.depthMask(false);RenderSystem.enableBlend();
      GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
      try{
        for(var part:m.fields){int g=part.group(),mat=part.mat();if(!m.visible[0][g]||mat<12||mat>=16)continue;field(p,m,0,part);p.safeGetUniform("Mode").set(5);emission(p,m.colors[mat]);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
      }finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}
      return true;
    }
    static void maps(ShaderInstance p,int mat){p.safeGetUniform("MaterialGlow").set(0f,0f,0f);p.setSampler("BaseMap",ASSET.texture(mat*2));p.setSampler("OrmMap",ASSET.texture(mat*2+1));}
    static void field(ShaderInstance p,Coal1Mesh m,int view,Coal1Mesh.Field part){int g=part.group();p.safeGetUniform("ModelViewMat").set(m.pose[view][m.parent(g)]);var w=m.weights[view][g];int[] c=part.ch();int n=c.length;
     p.safeGetUniform("Weights0").set(n>0?w[c[0]]:0,n>1?w[c[1]]:0,n>2?w[c[2]]:0,n>3?w[c[3]]:0);p.safeGetUniform("Weights1").set(n>4?w[c[4]]:0,n>5?w[c[5]]:0,0f);}
    static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}

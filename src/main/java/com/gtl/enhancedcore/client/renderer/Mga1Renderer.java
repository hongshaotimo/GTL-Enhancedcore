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
public final class Mga1Renderer {
    private static final MachineResidency.Asset<Mga1Mesh> ASSET=new MachineResidency.Asset<>(Mga1Mesh::new,
        m->{},2,MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/mage_assembler.png"),7),MachineTexture.Spec.mip(GTLEnhancedcore.id("textures/mage_assembler_field.png"),7));
    private static ShaderInstance program;
    private Mga1Renderer(){}
    public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
    @SubscribeEvent public static void register(RegisterShadersEvent event){
        program=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),GTLEnhancedcore.id("mage_assembler_mga1"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
            p->{for(var u:new String[]{"Mode","ModelViewMat","ProjMat","Light","OpticalSurface"})
                if(p.getUniform(u)==null){GTLEnhancedcore.LOGGER.warn("MGA-1 shader missing {}; retaining block structure",u);return;}
                program=p;ASSET.enable();});}
        catch(IOException|RuntimeException e){GTLEnhancedcore.LOGGER.warn("MGA-1 shader unavailable; retaining block structure",e);}
    }

    /** Render solid geometry first; authoring film is sorted after depth-writing metal and lot surfaces. */
    public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,com.gtl.enhancedcore.common.mga.Mga1Clock st,long tick,float partFrame,boolean fx){
      var p=program;if(p==null)return false;var m=ASSET.model();if(m==null)return false;m.sample(mv,st,tick,partFrame,fx);
      pass.begin(p,proj,light);RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();
      RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);
      p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
      p.setSampler("BaseMap",ASSET.texture(0));p.setSampler("OrmMap",ASSET.texture(1));p.safeGetUniform("Mode").set(fx?1:0);
      for(int i=0;i<67;i++){if(Mga1Mesh.TYPE[i]==2||!m.visible[i])continue;p.safeGetUniform("ModelViewMat").set(m.pose[i]);p.apply();m.body[i].riftRange(0,m.body[i].indexCount());}
      if(fx){RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
        try{p.safeGetUniform("Mode").set(2);for(int i=1;i<67;i++)if(Mga1Mesh.TYPE[i]==2&&m.visible[i]){
          p.safeGetUniform("ModelViewMat").set(m.pose[i]);p.apply();m.body[i].riftRange(0,m.body[i].indexCount());}}
        finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}}
      return true;
    }
}

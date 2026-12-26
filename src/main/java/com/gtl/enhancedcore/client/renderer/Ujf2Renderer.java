package com.gtl.enhancedcore.client.renderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.ujf.*;
import com.mojang.blaze3d.platform.GlStateManager;import com.mojang.blaze3d.systems.RenderSystem;import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;import java.io.IOException;import java.util.Locale;
import net.minecraftforge.api.distmarker.Dist;import net.minecraftforge.client.event.RegisterShadersEvent;import net.minecraftforge.eventbus.api.SubscribeEvent;import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;import org.lwjgl.opengl.GL11;
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Ujf2Renderer{
 private static final MachineResidency.Asset<Ujf2Mesh> ASSET=new MachineResidency.Asset<>(Ujf2Mesh::new,m->{},36,maps());
 private static ShaderInstance shader;
 static MachineTexture.Spec[] maps(){var specs=new MachineTexture.Spec[36];for(int i=0;i<18;i++){String n="textures/formed/universal_joint_factory/"+Ujf2Mesh.METALS[i].toLowerCase(Locale.ROOT);specs[2*i]=MachineTexture.Spec.mip(GTLEnhancedcore.id(n+".png"),9);specs[2*i+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(n+"_orm.png"),9);}return specs;}
 public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
 @SubscribeEvent public static void register(RegisterShadersEvent e){shader=null;try{e.registerShader(new ShaderInstance(e.getResourceProvider(),GTLEnhancedcore.id("universal_joint_factory_ujf2"),DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),p->{for(String k:new String[]{"ModelViewMat","ProjMat","Mode","Light","Emission","Weights0","Weights1","OpticalSurface"})if(p.getUniform(k)==null)return;shader=p;ASSET.enable();});}catch(IOException|RuntimeException x){GTLEnhancedcore.LOGGER.warn("UJF-2 shader unavailable; original blocks retained",x);}}
 public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,Ujf2Clock clock,long tick,float partial,boolean fx){var p=shader;var m=ASSET.model();if(p==null||m==null)return false;m.sample(mv,clock.frame(tick,partial));pass.begin(p,proj,light);
  RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);
  int prev=-1;for(var part:m.solids){int g=part.group();if(prev!=g){prev=g;p.safeGetUniform("ModelViewMat").set(m.pose[g]);}int mat=part.mat();if(mat<18){p.safeGetUniform("MaterialGlow").set(0f,0f,0f);p.setSampler("BaseMap",ASSET.sampler(mat*2));p.setSampler("OrmMap",ASSET.sampler(mat*2+1));p.safeGetUniform("Mode").set(0);}else{p.safeGetUniform("Mode").set(1);emission(p,m.colors[mat]);}p.apply();part.mesh().riftRange(part.first(),part.count());}
  // The field positions are already in housing coordinates. Only real paid/brief renewal motion owns optical glow.
  if(fx&&clock.state()==Ujf2Clock.RUN){RenderSystem.depthMask(false);RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);try{
   p.safeGetUniform("Mode").set(5);p.safeGetUniform("ModelViewMat").set(m.pose[0]);for(var part:m.fields){int g=part.group();if(m.active[g]!=part.mask())continue;var w=m.sampled[g];var c=part.channels();int n=c.length;p.safeGetUniform("Weights0").set(n>0?w[c[0]]:0f,n>1?w[c[1]]:0f,n>2?w[c[2]]:0f,n>3?w[c[3]]:0f);p.safeGetUniform("Weights1").set(n>4?w[c[4]]:0f,n>5?w[c[5]]:0f,0f);emission(p,m.colors[part.mat()]);p.apply();part.mesh().aepRange(0,part.mesh().indexCount());}
  }finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}}
  return true;
 }
 static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}
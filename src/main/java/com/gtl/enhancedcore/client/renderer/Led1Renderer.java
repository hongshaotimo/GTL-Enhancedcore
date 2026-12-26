package com.gtl.enhancedcore.client.renderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.led.*;
import com.mojang.blaze3d.platform.GlStateManager;import com.mojang.blaze3d.systems.RenderSystem;import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;import java.io.IOException;import java.util.Locale;
import net.minecraftforge.api.distmarker.Dist;import net.minecraftforge.client.event.RegisterShadersEvent;import net.minecraftforge.eventbus.api.SubscribeEvent;import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;import org.lwjgl.opengl.GL11;
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Led1Renderer{
 private static final MachineResidency.Asset<Led1Mesh> ASSET=new MachineResidency.Asset<>(Led1Mesh::new,m->{},35,maps());
 private static ShaderInstance shader;
 static MachineTexture.Spec[] maps(){var v=new MachineTexture.Spec[35];String root="textures/formed/lucid_etchdreamer/";for(int i=0;i<17;i++){int mat=i<12?i:i+13;String tex=root+Led1Mesh.NAMES[mat].toLowerCase(Locale.ROOT);v[2*i]=MachineTexture.Spec.mip(GTLEnhancedcore.id(tex+".png"),9);v[2*i+1]=MachineTexture.Spec.mip(GTLEnhancedcore.id(tex+(i<12?"_orm.png":"_e.png")),9);}v[34]=MachineTexture.Spec.mip(GTLEnhancedcore.id(root+"grain.png"),9);return v;}
 public static MachineResidency.Asset<?> previewAsset(){return ASSET;}
 @SubscribeEvent public static void register(RegisterShadersEvent e){shader=null;try{e.registerShader(new ShaderInstance(e.getResourceProvider(),GTLEnhancedcore.id("lucid_etchdreamer_led1"),DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),p->{for(String k:new String[]{"ModelViewMat","ProjMat","Mode","Light","Emission","OpticalSurface"})if(p.getUniform(k)==null)return;shader=p;ASSET.enable();});}catch(IOException|RuntimeException x){GTLEnhancedcore.LOGGER.warn("LED-1 shader unavailable; original blocks retained",x);}}
 public static boolean draw(GiantMachinePass pass,Matrix4f mv,Matrix4f proj,float light,Led1Clock clock,long tick,float partial,boolean fx){var p=shader;var m=ASSET.model();if(p==null||m==null)return false;m.sample(mv,clock,tick,partial);pass.begin(p,proj,light);
  RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.disableCull();RenderSystem.depthMask(true);RenderSystem.disableBlend();p.safeGetUniform("Light").set(Math.max(.035f,Math.min(1.45f,light)));p.safeGetUniform("ProjMat").set(proj);p.safeGetUniform("OpticalSurface").set(GiantMachinePass.writingMaterials()?2f:1f);p.safeGetUniform("Glow").set(fx?1f:0f);p.setSampler("GrainMap",ASSET.texture(34));float[] fc=RenderSystem.getShaderFogColor();p.safeGetUniform("FogTint").set(fc[0],fc[1],fc[2]);p.safeGetUniform("FogRange").set(clock.mode()==1?1e8f:RenderSystem.getShaderFogStart(),clock.mode()==1?2e8f:RenderSystem.getShaderFogEnd());
  boolean beams=fx && clock.state()==Led1Clock.RUN;for(var v:m.solid){if(m.off[v.g]||m.transientGroup[v.g]&&!beams)continue;int k=v.m;if(k<12||k>=25){int idx=k<12?k:k-13;p.setSampler("BaseMap",ASSET.texture(idx*2));p.setSampler("OrmMap",ASSET.texture(idx*2+1));p.safeGetUniform("Mode").set(k<12?0:2);}else{p.safeGetUniform("Mode").set(1);emission(p,m.color[k]);}draw(p,m,v);}
  RenderSystem.depthMask(false);RenderSystem.enableBlend();try{GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);p.safeGetUniform("Mode").set(3);for(var v:m.film){if(m.off[v.g]||m.transientGroup[v.g]&&!beams)continue;emission(p,m.color[v.m]);draw(p,m,v);}
  if(beams){GlStateManager._blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);p.safeGetUniform("Mode").set(5);for(var v:m.light){if(m.off[v.g])continue;emission(p,m.color[v.m]);draw(p,m,v);}}}
  finally{RenderSystem.depthMask(true);RenderSystem.disableBlend();}return true;
 }
 static void draw(ShaderInstance p,Led1Mesh m,Led1Mesh.Part v){p.safeGetUniform("ModelViewMat").set(m.pose[v.g]);p.apply();v.mesh.riftRange(v.first,v.count);}
 static void emission(ShaderInstance p,float[] c){p.safeGetUniform("Emission").set(c[0],c[1],c[2],c[3]);}
}
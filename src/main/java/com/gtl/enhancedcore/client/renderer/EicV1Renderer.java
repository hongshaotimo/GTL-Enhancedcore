
package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.machine.EicV1Presentation;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** Formed-only local hardware; neither JEI nor render paths touch blocks or production. */

public final class EicV1Renderer {
    private static final long NONE = EicV1Presentation.NONE;
    private EicV1Renderer(){}
 public static MachineResidency.Asset<?> previewAsset(){return Eic2Renderer.previewAsset();}
 public record Layout(Vec3 center, Matrix4f basis, AABB bounds){}
 public static Layout layout(MultiblockControllerMachine m){
   var p=EicV1Structure.placement(m);if(p==null)return null;var basis=p.basis();
   var lo=new Vector3f();var hi=new Vector3f();basis.transformAab(new Vector3f(-21.5f,-.5f,-13.5f),new Vector3f(21.5f,34.5f,11.5f),lo,hi);
   return new Layout(p.center(),basis,new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(p.center()));
 }
 static void world(RenderLevelStageEvent event,Matrix4f view,WorkableMultiblockMachine[] machines){
  var mc=Minecraft.getInstance();var level=mc.level;if(level==null)return;float partial=mc.isPaused()?0:event.getPartialTick();long now=level.getGameTime();
  boolean fx=GalaxyEffectSettings.quality()>0;var eye=event.getCamera().getPosition();
  try(var pass=new GiantMachinePass()){for(var m:machines){
   if(!EicV1Structure.target(m.getDefinition().getId())||!m.isFormed()||m.getLevel()!=level||m.getHolder().self().isRemoved())continue;
   var p=EicV1Structure.placement(m);if(p==null)continue;var l=layout(m);if(!MachineView.visible(event,l.bounds()))continue;
   var clock=EicV1Presentation.of(m);if(clock==null)continue;
   float f=0; boolean work=clock.start()!=NONE && clock.paid()>=clock.start() && now>=clock.start() && now-clock.start()<74;
   if(work)f=((now-clock.start())+partial)*2f;var mat=new Matrix4f();GiantMachinePass.worldFrame(mat,view,eye,p.origin(),p.basis());
   var sample=BlockPos.of(p.pos(0,15,7));float light=.22f+.78f*level.getMaxLocalRawBrightness(sample)/15f;
   Eic2Renderer.draw(pass,mat,event.getProjectionMatrix(),light,f,work&&fx&&!IGTLRenderDisabled.isRenderDisabled(m),clock.diamond());
  }}
 }
 public static void preview(Matrix4f frame,Matrix4f basis,Matrix4f projection){try(var pass=new GiantMachinePass()){Eic2Renderer.draw(pass,frame,projection,1f,0,false,false);}}
}

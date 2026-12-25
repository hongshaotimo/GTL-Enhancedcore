package com.gtl.enhancedcore.mixin.ujf;
import com.gtl.enhancedcore.client.preview.Ujf2PreviewOrder;
import com.gtl.enhancedcore.client.renderer.Ujf2ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import org.gtlcore.gtlcore.client.preview.*;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(value=PreviewSceneState.class,remap=false)
public abstract class Ujf2CachedSceneMixin{
 @WrapOperation(method="render",at=@At(value="INVOKE",target="Lorg/gtlcore/gtlcore/client/preview/PreviewMesh;draw(Lorg/joml/Matrix4f;FLcom/mojang/blaze3d/vertex/PoseStack;)V"),require=1)
 private void ujf2$cached(PreviewMesh mesh,Matrix4f view,float time,PoseStack stack,Operation<Void> orig,PreviewScenes.Key key,WorldSceneRenderer renderer,float partial){
  var pass=(Ujf2ScenePass)renderer;if(!pass.ujf2$has()){orig.call(mesh,view,time,stack);return;}
  Ujf2PreviewOrder.with(pass,()->orig.call(mesh,view,time,stack));
 }
}

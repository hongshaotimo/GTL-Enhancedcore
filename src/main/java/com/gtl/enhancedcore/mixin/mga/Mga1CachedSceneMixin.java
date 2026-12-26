package com.gtl.enhancedcore.mixin.mga;
import com.gtl.enhancedcore.client.preview.Mga1PreviewOrder;
import com.gtl.enhancedcore.client.renderer.Mga1ScenePass;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import org.gtlcore.gtlcore.client.preview.*;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(value=PreviewSceneState.class,remap=false)
public abstract class Mga1CachedSceneMixin{
 @WrapOperation(method="render",at=@At(value="INVOKE",target="Lorg/gtlcore/gtlcore/client/preview/PreviewMesh;draw(Lorg/joml/Matrix4f;FLcom/mojang/blaze3d/vertex/PoseStack;)V"),require=1)
 private void mga1$cached(PreviewMesh mesh,Matrix4f view,float time,PoseStack stack,Operation<Void> orig,PreviewScenes.Key key,WorldSceneRenderer renderer,float partial){
  var pass=(Mga1ScenePass)renderer;if(!pass.mga1$has()){orig.call(mesh,view,time,stack);return;}
  Mga1PreviewOrder.with(pass,()->orig.call(mesh,view,time,stack));
 }
}

package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.client.preview.Wfc2PreviewRoute;
import com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import org.gtlcore.gtlcore.client.preview.PreviewMesh;
import org.gtlcore.gtlcore.client.preview.PreviewSceneState;
import org.gtlcore.gtlcore.client.preview.PreviewScenes;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=PreviewSceneState.class,remap=false)
public abstract class Wfc2CachedSceneMixin {
    @WrapOperation(method="render",at=@At(value="INVOKE",target="Lorg/gtlcore/gtlcore/client/preview/PreviewMesh;draw(Lorg/joml/Matrix4f;FLcom/mojang/blaze3d/vertex/PoseStack;)V"),require=1)
    private void wfc2$cached(PreviewMesh mesh,Matrix4f view,float time,PoseStack stack,Operation<Void> original,
                             PreviewScenes.Key key,WorldSceneRenderer renderer,float partial){
        Wfc2PreviewRoute.cached(renderer,()->original.call(mesh,view,time,stack));
    }
}

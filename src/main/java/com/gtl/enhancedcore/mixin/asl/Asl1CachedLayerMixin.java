package com.gtl.enhancedcore.mixin.asl;
import com.gtl.enhancedcore.client.preview.Asl1PreviewRoute;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.RenderType;
import org.gtlcore.gtlcore.client.preview.PreviewMesh;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=PreviewMesh.class,remap=false)
public abstract class Asl1CachedLayerMixin {
    @ModifyExpressionValue(method="draw",at=@At(value="INVOKE",target="Ljava/util/List;get(I)Ljava/lang/Object;",ordinal=0),require=1)
    private Object asl$beforeGlass(Object layer){
        if(layer==RenderType.translucent())Asl1PreviewRoute.beforeGlass();
        return layer;
    }
}

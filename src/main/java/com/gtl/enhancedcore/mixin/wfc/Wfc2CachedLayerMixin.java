package com.gtl.enhancedcore.mixin.wfc;
import com.gtl.enhancedcore.client.preview.Wfc2PreviewRoute;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.RenderType;
import org.gtlcore.gtlcore.client.preview.PreviewMesh;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=PreviewMesh.class,remap=false)
public abstract class Wfc2CachedLayerMixin {
    @ModifyExpressionValue(method="draw",at=@At(value="INVOKE",target="Ljava/util/List;get(I)Ljava/lang/Object;",ordinal=0),require=1)
    private Object wfc2$beforeGlass(Object layer){
        if(layer==RenderType.translucent())Wfc2PreviewRoute.beforeGlass();
        return layer;
    }
}

package com.gtl.enhancedcore.mixin.ujf;
import com.gtl.enhancedcore.client.preview.Ujf2PreviewOrder;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.RenderType;
import org.gtlcore.gtlcore.client.preview.PreviewMesh;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.At;
@Mixin(value=PreviewMesh.class,remap=false)
public abstract class Ujf2CachedLayerMixin{
 @ModifyExpressionValue(method="draw",at=@At(value="INVOKE",target="Ljava/util/List;get(I)Ljava/lang/Object;",ordinal=0),require=1)
 private Object ujf2$beforeGlass(Object layer){if(layer==RenderType.translucent())Ujf2PreviewOrder.before();return layer;}
}

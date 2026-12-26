package com.gtl.enhancedcore.mixin.mex;
import com.gtl.enhancedcore.common.mex.Mex3Site;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.machine.UhvLayout",remap=false)
public abstract class Mex3OldLayoutMixin{
 @Inject(method="get",at=@At("HEAD"),cancellable=true) private static void mex3$noWheel(ResourceLocation id,CallbackInfoReturnable<Object> c){if("gtceu".equals(id.getNamespace())&&"mega_extractor".equals(id.getPath()))c.setReturnValue(null);}
}

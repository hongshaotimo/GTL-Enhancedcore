package com.gtl.enhancedcore.mixin.dfe;
import com.gtl.enhancedcore.common.dfe.Dfe1Site;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets="com.gtl.enhancedcore.common.structure.UhvLayout",remap=false)
public abstract class Dfe1OldMixin {
 @Inject(method="get",at=@At("HEAD"),cancellable=true,remap=false)
 private static void dfe$replace(ResourceLocation id,CallbackInfoReturnable<Object> ci){if(Dfe1Site.ID.equals(id)&&Dfe1Site.enabled())ci.setReturnValue(null);}
}

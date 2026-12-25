package com.gtl.enhancedcore.mixin.hs;
import com.gtl.enhancedcore.common.hs.Hs3Site;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets="com.gtl.enhancedcore.client.renderer.machine.UhvLayout",remap=false)
public abstract class Hs3LegacyClientMixin {
 @Inject(method="get",at=@At("HEAD"),cancellable=true,remap=false)
 private static void hs$replace(ResourceLocation id,CallbackInfoReturnable<Object> ci){if(Hs3Site.ID.equals(id)&&Hs3Site.enabled())ci.setReturnValue(null);}
}

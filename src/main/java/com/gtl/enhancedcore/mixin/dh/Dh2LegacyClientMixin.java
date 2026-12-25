package com.gtl.enhancedcore.mixin.dh;
import com.gtl.enhancedcore.common.dh.Dh2Site;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets="com.gtl.enhancedcore.client.renderer.machine.UhvLayout",remap=false)
public abstract class Dh2LegacyClientMixin {
 @Inject(method="get",at=@At("HEAD"),cancellable=true,remap=false)
 private static void dh$replace(ResourceLocation id,CallbackInfoReturnable<Object> ci){if(Dh2Site.ID.equals(id)&&Dh2Site.enabled())ci.setReturnValue(null);}
}

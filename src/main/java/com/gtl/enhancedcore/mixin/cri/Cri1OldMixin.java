package com.gtl.enhancedcore.mixin.cri;
import com.gtl.enhancedcore.common.cri.Cri1Site;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets={"com.gtl.enhancedcore.common.structure.UhvLayout","com.gtl.enhancedcore.client.renderer.machine.UhvLayout"},remap=false)
public abstract class Cri1OldMixin {
 @Inject(method="get",at=@At("HEAD"),cancellable=true,remap=false)
 private static void cri$replace(ResourceLocation id,CallbackInfoReturnable<Object> ci){if(Cri1Site.ID.equals(id)&&Cri1Site.enabled())ci.setReturnValue(null);}
}

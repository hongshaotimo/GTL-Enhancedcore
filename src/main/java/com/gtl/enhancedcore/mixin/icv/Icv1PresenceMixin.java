package com.gtl.enhancedcore.mixin.icv;

import com.gtl.enhancedcore.common.icv.Icv1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Icv1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void icv$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Icv1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
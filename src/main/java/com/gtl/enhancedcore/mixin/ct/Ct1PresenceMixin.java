package com.gtl.enhancedcore.mixin.ct;

import com.gtl.enhancedcore.common.ct.Ct1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Ct1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void ct$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Ct1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
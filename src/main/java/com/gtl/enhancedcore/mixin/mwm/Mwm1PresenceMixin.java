package com.gtl.enhancedcore.mixin.mwm;

import com.gtl.enhancedcore.common.mwm.Mwm1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mwm1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mwm$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mwm1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
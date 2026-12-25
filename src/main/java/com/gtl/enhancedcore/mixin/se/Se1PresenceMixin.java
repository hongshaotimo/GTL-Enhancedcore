package com.gtl.enhancedcore.mixin.se;

import com.gtl.enhancedcore.common.se.Se1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Se1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void se$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Se1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
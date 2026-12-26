package com.gtl.enhancedcore.mixin.led;

import com.gtl.enhancedcore.common.led.Led1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Led1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void led$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Led1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
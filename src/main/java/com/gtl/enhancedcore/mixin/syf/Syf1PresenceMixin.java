package com.gtl.enhancedcore.mixin.syf;

import com.gtl.enhancedcore.common.syf.Syf1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Syf1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void syf$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Syf1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
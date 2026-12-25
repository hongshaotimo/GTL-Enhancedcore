package com.gtl.enhancedcore.mixin.aec;

import com.gtl.enhancedcore.common.aec.Aec1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Aec1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void aec$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Aec1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
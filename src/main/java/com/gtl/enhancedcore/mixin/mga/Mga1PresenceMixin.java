package com.gtl.enhancedcore.mixin.mga;

import com.gtl.enhancedcore.common.mga.Mga1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mga1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mga$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mga1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
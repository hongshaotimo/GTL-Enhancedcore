package com.gtl.enhancedcore.mixin.hlc;

import com.gtl.enhancedcore.common.hlc.Hlc1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Hlc1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void hlc$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Hlc1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
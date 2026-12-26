package com.gtl.enhancedcore.mixin.mex;

import com.gtl.enhancedcore.common.mex.Mex3Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mex3PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mex$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mex3Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
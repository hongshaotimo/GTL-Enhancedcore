package com.gtl.enhancedcore.mixin.mpr;

import com.gtl.enhancedcore.common.mpr.Mpr1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mpr1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mpr$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mpr1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
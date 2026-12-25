package com.gtl.enhancedcore.mixin.dh;

import com.gtl.enhancedcore.common.dh.Dh2Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Dh2PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void dh$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Dh2Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
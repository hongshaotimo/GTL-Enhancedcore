package com.gtl.enhancedcore.mixin.ujf;

import com.gtl.enhancedcore.common.ujf.Ujf2Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Ujf2PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void ujf$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Ujf2Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
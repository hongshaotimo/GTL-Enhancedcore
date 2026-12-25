package com.gtl.enhancedcore.mixin.hfbr;

import com.gtl.enhancedcore.common.hfbr.Hfbr1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Hfbr1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void hfbr$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Hfbr1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
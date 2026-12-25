package com.gtl.enhancedcore.mixin.mdi;

import com.gtl.enhancedcore.common.mdi.Mdi2Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mdi2PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mdi$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mdi2Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
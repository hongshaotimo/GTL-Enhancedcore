package com.gtl.enhancedcore.mixin.cd;

import com.gtl.enhancedcore.common.cd.Cd1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Cd1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void cd$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Cd1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
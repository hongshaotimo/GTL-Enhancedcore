package com.gtl.enhancedcore.mixin.sal;

import com.gtl.enhancedcore.common.sal.Sal4Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Sal4PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void sal$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Sal4Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
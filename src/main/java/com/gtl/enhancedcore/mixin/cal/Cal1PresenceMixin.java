package com.gtl.enhancedcore.mixin.cal;

import com.gtl.enhancedcore.common.cal.Cal1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Cal1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void cal$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Cal1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
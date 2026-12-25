package com.gtl.enhancedcore.mixin.coal;

import com.gtl.enhancedcore.common.coal.Coal1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Coal1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void coal$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Coal1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
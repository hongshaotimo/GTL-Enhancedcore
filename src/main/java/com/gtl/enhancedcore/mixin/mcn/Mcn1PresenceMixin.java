package com.gtl.enhancedcore.mixin.mcn;

import com.gtl.enhancedcore.common.mcn.Mcn1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mcn1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mcn$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mcn1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
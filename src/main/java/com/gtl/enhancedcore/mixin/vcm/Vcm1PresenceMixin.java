package com.gtl.enhancedcore.mixin.vcm;

import com.gtl.enhancedcore.common.vcm.Vcm1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Vcm1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void vcm$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Vcm1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
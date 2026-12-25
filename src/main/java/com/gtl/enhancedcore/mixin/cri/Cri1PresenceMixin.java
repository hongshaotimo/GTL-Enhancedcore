package com.gtl.enhancedcore.mixin.cri;

import com.gtl.enhancedcore.common.cri.Cri1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Cri1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void cri$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Cri1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
package com.gtl.enhancedcore.mixin.asc;

import com.gtl.enhancedcore.common.asc.Asc1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Asc1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void asc$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Asc1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
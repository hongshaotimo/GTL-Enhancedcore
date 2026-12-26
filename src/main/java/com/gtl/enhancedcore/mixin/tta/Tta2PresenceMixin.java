package com.gtl.enhancedcore.mixin.tta;

import com.gtl.enhancedcore.common.tta.Tta2Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Tta2PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void tta$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Tta2Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
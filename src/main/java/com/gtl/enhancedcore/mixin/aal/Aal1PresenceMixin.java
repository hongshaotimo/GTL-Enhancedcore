package com.gtl.enhancedcore.mixin.aal;

import com.gtl.enhancedcore.common.aal.Aal1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Aal1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void aal$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Aal1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
package com.gtl.enhancedcore.mixin.are;

import com.gtl.enhancedcore.common.are.Are1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Are1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void are$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Are1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
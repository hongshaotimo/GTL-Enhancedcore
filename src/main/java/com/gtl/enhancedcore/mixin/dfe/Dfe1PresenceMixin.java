package com.gtl.enhancedcore.mixin.dfe;

import com.gtl.enhancedcore.common.dfe.Dfe1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Dfe1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void dfe$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Dfe1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
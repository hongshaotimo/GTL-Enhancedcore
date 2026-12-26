package com.gtl.enhancedcore.mixin.elp;

import com.gtl.enhancedcore.common.elp.Elp1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Elp1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void elp$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Elp1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
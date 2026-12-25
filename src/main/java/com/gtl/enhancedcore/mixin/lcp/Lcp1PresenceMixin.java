package com.gtl.enhancedcore.mixin.lcp;
import com.gtl.enhancedcore.common.lcp.Lcp1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Lcp1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void lcp$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Lcp1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
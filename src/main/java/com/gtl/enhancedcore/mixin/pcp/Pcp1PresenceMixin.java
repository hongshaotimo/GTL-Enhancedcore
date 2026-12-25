package com.gtl.enhancedcore.mixin.pcp;
import com.gtl.enhancedcore.common.pcp.Pcp1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Pcp1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void pcp$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Pcp1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
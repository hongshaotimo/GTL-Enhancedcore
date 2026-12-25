package com.gtl.enhancedcore.mixin.mlf;
import com.gtl.enhancedcore.common.mlf.Mlf1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mlf1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mlf$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mlf1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
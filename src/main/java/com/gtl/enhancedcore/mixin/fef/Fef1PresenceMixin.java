package com.gtl.enhancedcore.mixin.fef;
import com.gtl.enhancedcore.common.fef.Fef1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Fef1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void fef$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Fef1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
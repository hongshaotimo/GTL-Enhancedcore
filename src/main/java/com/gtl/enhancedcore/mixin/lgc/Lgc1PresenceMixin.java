package com.gtl.enhancedcore.mixin.lgc;
import com.gtl.enhancedcore.common.lgc.Lgc1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Lgc1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void lgc$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Lgc1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
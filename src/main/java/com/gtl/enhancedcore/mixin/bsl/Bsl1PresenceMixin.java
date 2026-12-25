package com.gtl.enhancedcore.mixin.bsl;
import com.gtl.enhancedcore.common.bsl.Bsl1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Bsl1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void bsl$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Bsl1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
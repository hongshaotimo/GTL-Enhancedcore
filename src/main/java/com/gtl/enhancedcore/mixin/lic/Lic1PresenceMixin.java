package com.gtl.enhancedcore.mixin.lic;
import com.gtl.enhancedcore.common.lic.Lic1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Lic1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void lic$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Lic1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
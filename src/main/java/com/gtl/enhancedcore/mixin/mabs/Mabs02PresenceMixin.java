package com.gtl.enhancedcore.mixin.mabs;
import com.gtl.enhancedcore.common.mabs.Mabs02Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Mabs02PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void mabs$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Mabs02Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
package com.gtl.enhancedcore.mixin.sbs;
import com.gtl.enhancedcore.common.sbs.Sbs1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Sbs1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void sbs$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Sbs1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
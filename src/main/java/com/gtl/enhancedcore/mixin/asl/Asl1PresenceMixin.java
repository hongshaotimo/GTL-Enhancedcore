package com.gtl.enhancedcore.mixin.asl;
import com.gtl.enhancedcore.common.asl.Asl1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Asl1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void asl$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Asl1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
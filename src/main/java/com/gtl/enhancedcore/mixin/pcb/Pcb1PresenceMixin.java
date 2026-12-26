package com.gtl.enhancedcore.mixin.pcb;

import com.gtl.enhancedcore.common.pcb.Pcb1Site;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.gtl.enhancedcore.client.renderer.ShellClient",remap=false) public abstract class Pcb1PresenceMixin {
@Inject(method="any",at=@At("RETURN"),cancellable=true)private static void pcb$include(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValueZ()&&Pcb1Site.any(Minecraft.getInstance().level))ci.setReturnValue(true);}
}
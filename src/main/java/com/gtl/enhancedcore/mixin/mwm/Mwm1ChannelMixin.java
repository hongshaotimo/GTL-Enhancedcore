package com.gtl.enhancedcore.mixin.mwm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mwm.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mwm1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mwm$channel(CallbackInfo ci){Mwm1Network.register();}
}
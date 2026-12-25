package com.gtl.enhancedcore.mixin.mdi;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mdi.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mdi2ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mdi$channel(CallbackInfo ci){Mdi2Network.register();}
}
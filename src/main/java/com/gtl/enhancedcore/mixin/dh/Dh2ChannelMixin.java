package com.gtl.enhancedcore.mixin.dh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dh.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Dh2ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void dh$channel(CallbackInfo ci){Dh2Network.register();}
}
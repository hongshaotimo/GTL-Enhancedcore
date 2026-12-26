package com.gtl.enhancedcore.mixin.syf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.syf.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Syf1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void syf$channel(CallbackInfo ci){Syf1Network.register();}
}
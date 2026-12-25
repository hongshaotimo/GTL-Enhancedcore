package com.gtl.enhancedcore.mixin.lgc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lgc.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Lgc1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void lgc$channel(CallbackInfo ci){Lgc1Network.register();}
}
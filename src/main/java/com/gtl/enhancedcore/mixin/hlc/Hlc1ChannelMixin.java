package com.gtl.enhancedcore.mixin.hlc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hlc.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Hlc1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void hlc$channel(CallbackInfo ci){Hlc1Network.register();}
}
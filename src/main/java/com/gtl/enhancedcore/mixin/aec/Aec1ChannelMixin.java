package com.gtl.enhancedcore.mixin.aec;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aec.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Aec1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void aec$channel(CallbackInfo ci){Aec1Network.register();}
}
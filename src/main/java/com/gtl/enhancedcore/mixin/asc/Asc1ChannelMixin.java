package com.gtl.enhancedcore.mixin.asc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.asc.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Asc1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void asc$channel(CallbackInfo ci){Asc1Network.register();}
}
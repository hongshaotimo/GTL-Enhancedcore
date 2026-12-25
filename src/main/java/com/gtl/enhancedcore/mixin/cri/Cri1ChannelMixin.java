package com.gtl.enhancedcore.mixin.cri;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cri.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Cri1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void cri$channel(CallbackInfo ci){Cri1Network.register();}
}
package com.gtl.enhancedcore.mixin.lcp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lcp.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Lcp1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void lcp$channel(CallbackInfo ci){Lcp1Network.register();}
}
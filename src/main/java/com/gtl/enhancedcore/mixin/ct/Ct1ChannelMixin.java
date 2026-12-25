package com.gtl.enhancedcore.mixin.ct;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.ct.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Ct1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void ct$channel(CallbackInfo ci){Ct1Network.register();}
}
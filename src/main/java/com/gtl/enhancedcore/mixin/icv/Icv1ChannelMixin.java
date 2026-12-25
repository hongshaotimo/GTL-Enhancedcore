package com.gtl.enhancedcore.mixin.icv;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.icv.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Icv1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void icv$channel(CallbackInfo ci){Icv1Network.register();}
}
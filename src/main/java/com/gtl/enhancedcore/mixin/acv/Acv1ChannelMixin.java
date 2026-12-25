package com.gtl.enhancedcore.mixin.acv;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.acv.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Acv1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void acv$channel(CallbackInfo ci){Acv1Network.register();}
}
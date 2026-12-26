package com.gtl.enhancedcore.mixin.led;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.led.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Led1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void led$channel(CallbackInfo ci){Led1Network.register();}
}
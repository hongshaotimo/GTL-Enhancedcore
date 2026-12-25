package com.gtl.enhancedcore.mixin.se;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.se.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Se1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void se$channel(CallbackInfo ci){Se1Network.register();}
}
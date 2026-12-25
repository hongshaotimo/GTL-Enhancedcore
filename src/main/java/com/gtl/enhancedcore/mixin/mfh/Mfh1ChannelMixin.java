package com.gtl.enhancedcore.mixin.mfh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mfh.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mfh1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mfh$channel(CallbackInfo ci){Mfh1Network.register();}
}
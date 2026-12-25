package com.gtl.enhancedcore.mixin.mcn;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mcn.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mcn1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mcn$channel(CallbackInfo ci){Mcn1Network.register();}
}
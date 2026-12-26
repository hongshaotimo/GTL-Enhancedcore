package com.gtl.enhancedcore.mixin.mex;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mex.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mex3ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mex$channel(CallbackInfo ci){Mex3Network.register();}
}
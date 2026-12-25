package com.gtl.enhancedcore.mixin.fef;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.fef.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Fef1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void fef$channel(CallbackInfo ci){Fef1Network.register();}
}
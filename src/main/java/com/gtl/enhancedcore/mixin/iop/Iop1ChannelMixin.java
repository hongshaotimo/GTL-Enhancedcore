package com.gtl.enhancedcore.mixin.iop;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.iop.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Iop1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void iop$channel(CallbackInfo ci){Iop1Network.register();}
}
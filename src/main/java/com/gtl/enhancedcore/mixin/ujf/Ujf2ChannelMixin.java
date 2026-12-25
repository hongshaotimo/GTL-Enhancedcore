package com.gtl.enhancedcore.mixin.ujf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.ujf.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Ujf2ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void ujf$channel(CallbackInfo ci){Ujf2Network.register();}
}
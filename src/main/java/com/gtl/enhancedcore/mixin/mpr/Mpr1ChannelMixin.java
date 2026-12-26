package com.gtl.enhancedcore.mixin.mpr;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mpr.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mpr1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mpr$channel(CallbackInfo ci){Mpr1Network.register();}
}
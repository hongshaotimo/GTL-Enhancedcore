package com.gtl.enhancedcore.mixin.mabs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mabs.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mabs02ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mabs$channel(CallbackInfo ci){Mabs02Network.register();}
}
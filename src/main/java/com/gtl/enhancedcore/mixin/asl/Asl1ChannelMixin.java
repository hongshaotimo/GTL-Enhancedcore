package com.gtl.enhancedcore.mixin.asl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.asl.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Asl1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void asl$channel(CallbackInfo ci){Asl1Network.register();}
}
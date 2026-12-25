package com.gtl.enhancedcore.mixin.cd;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cd.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Cd1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void cd$channel(CallbackInfo ci){Cd1Network.register();}
}
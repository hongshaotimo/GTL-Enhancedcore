package com.gtl.enhancedcore.mixin.elp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.elp.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Elp1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void elp$channel(CallbackInfo ci){Elp1Network.register();}
}
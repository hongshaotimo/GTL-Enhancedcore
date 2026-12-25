package com.gtl.enhancedcore.mixin.lic;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lic.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Lic1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void lic$channel(CallbackInfo ci){Lic1Network.register();}
}
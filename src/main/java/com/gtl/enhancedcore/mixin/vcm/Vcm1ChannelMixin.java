package com.gtl.enhancedcore.mixin.vcm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.vcm.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Vcm1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void vcm$channel(CallbackInfo ci){Vcm1Network.register();}
}
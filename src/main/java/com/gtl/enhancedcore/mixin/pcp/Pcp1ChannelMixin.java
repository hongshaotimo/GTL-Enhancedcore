package com.gtl.enhancedcore.mixin.pcp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.pcp.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Pcp1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void pcp$channel(CallbackInfo ci){Pcp1Network.register();}
}
package com.gtl.enhancedcore.mixin.hfbr;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hfbr.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Hfbr1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void hfbr$channel(CallbackInfo ci){Hfbr1Network.register();}
}
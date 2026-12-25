package com.gtl.enhancedcore.mixin.sbs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sbs.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Sbs1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void sbs$channel(CallbackInfo ci){Sbs1Network.register();}
}
package com.gtl.enhancedcore.mixin.aio;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aio.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Aio1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void aio$channel(CallbackInfo ci){Aio1Network.register();}
}
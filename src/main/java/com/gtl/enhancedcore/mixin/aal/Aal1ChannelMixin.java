package com.gtl.enhancedcore.mixin.aal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aal.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Aal1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void aal$channel(CallbackInfo ci){Aal1Network.register();}
}
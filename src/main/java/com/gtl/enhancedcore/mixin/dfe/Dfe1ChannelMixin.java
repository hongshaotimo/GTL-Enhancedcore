package com.gtl.enhancedcore.mixin.dfe;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dfe.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Dfe1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void dfe$channel(CallbackInfo ci){Dfe1Network.register();}
}
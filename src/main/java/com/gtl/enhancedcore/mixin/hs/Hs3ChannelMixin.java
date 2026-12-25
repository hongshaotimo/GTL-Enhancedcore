package com.gtl.enhancedcore.mixin.hs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hs.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Hs3ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void hs$channel(CallbackInfo ci){Hs3Network.register();}
}
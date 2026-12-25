package com.gtl.enhancedcore.mixin.are;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.are.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Are1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void are$channel(CallbackInfo ci){Are1Network.register();}
}
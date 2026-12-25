package com.gtl.enhancedcore.mixin.coal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.coal.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Coal1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void coal$channel(CallbackInfo ci){Coal1Network.register();}
}
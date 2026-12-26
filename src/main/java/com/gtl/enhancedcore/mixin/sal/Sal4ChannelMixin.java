package com.gtl.enhancedcore.mixin.sal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sal.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Sal4ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void sal$channel(CallbackInfo ci){Sal4Network.register();}
}
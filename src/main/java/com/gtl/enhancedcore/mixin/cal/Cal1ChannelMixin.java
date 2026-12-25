package com.gtl.enhancedcore.mixin.cal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cal.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Cal1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void cal$channel(CallbackInfo ci){Cal1Network.register();}
}
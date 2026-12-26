package com.gtl.enhancedcore.mixin.pcb;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.pcb.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Pcb1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void pcb$channel(CallbackInfo ci){Pcb1Network.register();}
}
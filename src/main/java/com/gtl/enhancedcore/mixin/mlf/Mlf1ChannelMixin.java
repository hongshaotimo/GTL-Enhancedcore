package com.gtl.enhancedcore.mixin.mlf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mlf.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Mlf1ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void mlf$channel(CallbackInfo ci){Mlf1Network.register();}
}
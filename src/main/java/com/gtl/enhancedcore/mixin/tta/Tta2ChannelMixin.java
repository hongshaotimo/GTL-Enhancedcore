package com.gtl.enhancedcore.mixin.tta;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.tta.*;
@Mixin(value=com.gtl.enhancedcore.common.structure.ShellBridge.class,remap=false)
public abstract class Tta2ChannelMixin {
    @Inject(method="register",at=@At("HEAD")) private static void tta$channel(CallbackInfo ci){Tta2Network.register();}
}
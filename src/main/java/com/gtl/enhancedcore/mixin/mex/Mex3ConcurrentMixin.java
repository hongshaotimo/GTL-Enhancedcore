package com.gtl.enhancedcore.mixin.mex;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mex.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Mex3ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void mex$advance(MetaMachine m,CallbackInfo ci){Mex3Site.paid(m);}
}
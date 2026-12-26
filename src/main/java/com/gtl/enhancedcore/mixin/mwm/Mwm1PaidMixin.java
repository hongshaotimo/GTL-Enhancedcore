package com.gtl.enhancedcore.mixin.mwm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mwm.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Mwm1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void mwm$advance(MetaMachine m,CallbackInfo ci){Mwm1Site.paid(m);}
}
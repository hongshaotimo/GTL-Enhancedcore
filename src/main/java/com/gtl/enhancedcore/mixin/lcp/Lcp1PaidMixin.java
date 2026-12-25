package com.gtl.enhancedcore.mixin.lcp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lcp.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Lcp1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void lcp$advance(MetaMachine m,CallbackInfo ci){Lcp1Site.paid(m);}
}
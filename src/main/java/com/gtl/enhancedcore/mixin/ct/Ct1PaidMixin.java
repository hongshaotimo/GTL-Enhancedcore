package com.gtl.enhancedcore.mixin.ct;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.ct.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Ct1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void ct$advance(MetaMachine m,CallbackInfo ci){Ct1Site.paid(m);}
}
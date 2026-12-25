package com.gtl.enhancedcore.mixin.vcm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.vcm.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Vcm1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void vcm$advance(MetaMachine m,CallbackInfo ci){Vcm1Site.paid(m);}
}
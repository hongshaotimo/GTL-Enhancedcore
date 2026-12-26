package com.gtl.enhancedcore.mixin.mpr;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mpr.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Mpr1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void mpr$advance(MetaMachine m,CallbackInfo ci){Mpr1Site.paid(m);}
}
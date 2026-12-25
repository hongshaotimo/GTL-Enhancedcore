package com.gtl.enhancedcore.mixin.bsl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.bsl.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Bsl1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void bsl$advance(MetaMachine m,CallbackInfo ci){Bsl1Site.paid(m);}
}
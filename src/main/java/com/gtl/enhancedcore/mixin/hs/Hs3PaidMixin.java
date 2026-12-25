package com.gtl.enhancedcore.mixin.hs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hs.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Hs3PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void hs$advance(MetaMachine m,CallbackInfo ci){Hs3Site.paid(m);}
}
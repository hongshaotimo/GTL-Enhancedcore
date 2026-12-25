package com.gtl.enhancedcore.mixin.avd;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.avd.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Avd1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void avd$advance(MetaMachine m,CallbackInfo ci){Avd1Site.paid(m);}
}
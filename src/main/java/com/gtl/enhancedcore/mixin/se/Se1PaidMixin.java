package com.gtl.enhancedcore.mixin.se;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.se.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Se1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void se$advance(MetaMachine m,CallbackInfo ci){Se1Site.paid(m);}
}
package com.gtl.enhancedcore.mixin.coal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.coal.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Coal1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void coal$advance(MetaMachine m,CallbackInfo ci){Coal1Site.paid(m);}
}
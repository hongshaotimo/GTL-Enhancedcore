package com.gtl.enhancedcore.mixin.cal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cal.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Cal1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void cal$advance(MetaMachine m,CallbackInfo ci){Cal1Site.paid(m);}
}
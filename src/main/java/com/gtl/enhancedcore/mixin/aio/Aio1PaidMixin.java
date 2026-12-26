package com.gtl.enhancedcore.mixin.aio;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aio.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Aio1PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void aio$advance(MetaMachine m,CallbackInfo ci){Aio1Site.paid(m);}
}
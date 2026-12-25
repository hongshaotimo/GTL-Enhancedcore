package com.gtl.enhancedcore.mixin.acv;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.acv.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Acv1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void acv$advance(MetaMachine m,CallbackInfo ci){Acv1Site.paid(m);}
}
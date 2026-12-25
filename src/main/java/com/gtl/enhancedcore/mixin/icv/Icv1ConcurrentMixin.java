package com.gtl.enhancedcore.mixin.icv;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.icv.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Icv1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void icv$advance(MetaMachine m,CallbackInfo ci){Icv1Site.paid(m);}
}
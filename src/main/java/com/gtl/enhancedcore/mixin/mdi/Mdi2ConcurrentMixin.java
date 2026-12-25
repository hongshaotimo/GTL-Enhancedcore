package com.gtl.enhancedcore.mixin.mdi;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mdi.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Mdi2ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void mdi$advance(MetaMachine m,CallbackInfo ci){Mdi2Site.paid(m);}
}
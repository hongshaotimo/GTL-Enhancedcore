package com.gtl.enhancedcore.mixin.mabs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mabs.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Mabs02ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void mabs$advance(MetaMachine m,CallbackInfo ci){Mabs02Site.paid(m);}
}
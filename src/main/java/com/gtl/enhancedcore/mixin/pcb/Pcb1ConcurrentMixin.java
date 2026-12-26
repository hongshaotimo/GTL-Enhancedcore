package com.gtl.enhancedcore.mixin.pcb;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.pcb.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Pcb1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void pcb$advance(MetaMachine m,CallbackInfo ci){Pcb1Site.paid(m);}
}
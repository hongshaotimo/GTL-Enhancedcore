package com.gtl.enhancedcore.mixin.iop;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.iop.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Iop1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void iop$advance(MetaMachine m,CallbackInfo ci){Iop1Site.paid(m);}
}
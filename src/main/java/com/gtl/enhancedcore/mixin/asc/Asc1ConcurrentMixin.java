package com.gtl.enhancedcore.mixin.asc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.asc.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Asc1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void asc$advance(MetaMachine m,CallbackInfo ci){Asc1Site.paid(m);}
}
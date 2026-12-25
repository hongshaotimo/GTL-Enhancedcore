package com.gtl.enhancedcore.mixin.pcp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.pcp.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Pcp1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void pcp$advance(MetaMachine m,CallbackInfo ci){Pcp1Site.paid(m);}
}
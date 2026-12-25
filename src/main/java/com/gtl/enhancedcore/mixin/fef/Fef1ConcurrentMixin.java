package com.gtl.enhancedcore.mixin.fef;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.fef.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Fef1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void fef$advance(MetaMachine m,CallbackInfo ci){Fef1Site.paid(m);}
}
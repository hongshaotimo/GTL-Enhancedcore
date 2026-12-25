package com.gtl.enhancedcore.mixin.lgc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lgc.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Lgc1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void lgc$advance(MetaMachine m,CallbackInfo ci){Lgc1Site.paid(m);}
}
package com.gtl.enhancedcore.mixin.mga;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mga.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Mga1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void mga$advance(MetaMachine m,CallbackInfo ci){Mga1Site.paid(m);}
}
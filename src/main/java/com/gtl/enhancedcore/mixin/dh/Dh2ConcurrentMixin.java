package com.gtl.enhancedcore.mixin.dh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dh.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Dh2ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void dh$advance(MetaMachine m,CallbackInfo ci){Dh2Site.paid(m);}
}
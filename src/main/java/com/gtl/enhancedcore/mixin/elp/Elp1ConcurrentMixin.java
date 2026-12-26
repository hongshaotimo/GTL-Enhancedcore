package com.gtl.enhancedcore.mixin.elp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.elp.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Elp1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void elp$advance(MetaMachine m,CallbackInfo ci){Elp1Site.paid(m);}
}
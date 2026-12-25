package com.gtl.enhancedcore.mixin.cd;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cd.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Cd1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void cd$advance(MetaMachine m,CallbackInfo ci){Cd1Site.paid(m);}
}
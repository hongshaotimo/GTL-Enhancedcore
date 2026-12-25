package com.gtl.enhancedcore.mixin.lic;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lic.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Lic1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void lic$advance(MetaMachine m,CallbackInfo ci){Lic1Site.paid(m);}
}
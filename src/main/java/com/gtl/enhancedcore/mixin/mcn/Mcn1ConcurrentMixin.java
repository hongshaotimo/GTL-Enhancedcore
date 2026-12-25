package com.gtl.enhancedcore.mixin.mcn;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mcn.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Mcn1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void mcn$advance(MetaMachine m,CallbackInfo ci){Mcn1Site.paid(m);}
}
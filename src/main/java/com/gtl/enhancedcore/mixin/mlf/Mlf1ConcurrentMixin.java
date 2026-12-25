package com.gtl.enhancedcore.mixin.mlf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mlf.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Mlf1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void mlf$advance(MetaMachine m,CallbackInfo ci){Mlf1Site.paid(m);}
}
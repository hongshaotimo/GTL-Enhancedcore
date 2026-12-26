package com.gtl.enhancedcore.mixin.syf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.syf.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Syf1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void syf$advance(MetaMachine m,CallbackInfo ci){Syf1Site.paid(m);}
}
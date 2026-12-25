package com.gtl.enhancedcore.mixin.mfh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mfh.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Mfh1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void mfh$advance(MetaMachine m,CallbackInfo ci){Mfh1Site.paid(m);}
}
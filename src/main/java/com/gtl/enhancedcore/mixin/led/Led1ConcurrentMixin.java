package com.gtl.enhancedcore.mixin.led;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.led.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Led1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void led$advance(MetaMachine m,CallbackInfo ci){Led1Site.paid(m);}
}
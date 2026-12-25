package com.gtl.enhancedcore.mixin.hfbr;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hfbr.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Hfbr1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void hfbr$advance(MetaMachine m,CallbackInfo ci){Hfbr1Site.paid(m);}
}
package com.gtl.enhancedcore.mixin.sbs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sbs.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Sbs1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void sbs$advance(MetaMachine m,CallbackInfo ci){Sbs1Site.paid(m);}
}
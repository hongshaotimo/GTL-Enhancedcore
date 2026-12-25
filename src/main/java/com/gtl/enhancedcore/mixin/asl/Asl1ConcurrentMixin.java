package com.gtl.enhancedcore.mixin.asl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.asl.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Asl1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void asl$advance(MetaMachine m,CallbackInfo ci){Asl1Site.paid(m);}
}
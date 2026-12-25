package com.gtl.enhancedcore.mixin.aec;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aec.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Aec1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void aec$advance(MetaMachine m,CallbackInfo ci){Aec1Site.paid(m);}
}
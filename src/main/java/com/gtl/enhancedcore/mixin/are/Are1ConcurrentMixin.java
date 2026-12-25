package com.gtl.enhancedcore.mixin.are;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.are.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Are1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void are$advance(MetaMachine m,CallbackInfo ci){Are1Site.paid(m);}
}
package com.gtl.enhancedcore.mixin.dfe;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dfe.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Dfe1ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void dfe$advance(MetaMachine m,CallbackInfo ci){Dfe1Site.paid(m);}
}
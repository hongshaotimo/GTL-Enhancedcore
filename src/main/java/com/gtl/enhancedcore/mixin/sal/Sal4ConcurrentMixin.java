package com.gtl.enhancedcore.mixin.sal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sal.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.Spq4Presentation.class,remap=false)
public abstract class Sal4ConcurrentMixin {
    @Inject(method="paidAdvance",at=@At("HEAD")) private static void sal$advance(MetaMachine m,CallbackInfo ci){Sal4Site.paid(m);}
}
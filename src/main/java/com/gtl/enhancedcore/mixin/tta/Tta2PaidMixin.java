package com.gtl.enhancedcore.mixin.tta;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.tta.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
@Mixin(value=com.gtl.enhancedcore.common.machine.FactoryPresentation.class,remap=false)
public abstract class Tta2PaidMixin {
    @Inject(method="worked",at=@At("HEAD")) private static void tta$advance(MetaMachine m,CallbackInfo ci){Tta2Site.paid(m);}
}
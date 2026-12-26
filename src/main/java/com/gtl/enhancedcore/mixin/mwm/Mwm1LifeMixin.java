package com.gtl.enhancedcore.mixin.mwm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mwm.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mwm1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mwm$load(MultiblockControllerMachine m,CallbackInfo ci){Mwm1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mwm$unload(MultiblockControllerMachine m,CallbackInfo ci){Mwm1Site.untrack(m);}
}
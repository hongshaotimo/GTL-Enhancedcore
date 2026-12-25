package com.gtl.enhancedcore.mixin.mdi;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mdi.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mdi2LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mdi$load(MultiblockControllerMachine m,CallbackInfo ci){Mdi2Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mdi$unload(MultiblockControllerMachine m,CallbackInfo ci){Mdi2Site.untrack(m);}
}
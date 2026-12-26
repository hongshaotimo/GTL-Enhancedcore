package com.gtl.enhancedcore.mixin.mpr;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mpr.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mpr1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mpr$load(MultiblockControllerMachine m,CallbackInfo ci){Mpr1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mpr$unload(MultiblockControllerMachine m,CallbackInfo ci){Mpr1Site.untrack(m);}
}
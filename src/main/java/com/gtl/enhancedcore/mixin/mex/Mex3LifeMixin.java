package com.gtl.enhancedcore.mixin.mex;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mex.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mex3LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mex$load(MultiblockControllerMachine m,CallbackInfo ci){Mex3Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mex$unload(MultiblockControllerMachine m,CallbackInfo ci){Mex3Site.untrack(m);}
}
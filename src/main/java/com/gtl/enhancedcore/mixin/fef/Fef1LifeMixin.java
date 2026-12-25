package com.gtl.enhancedcore.mixin.fef;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.fef.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Fef1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void fef$load(MultiblockControllerMachine m,CallbackInfo ci){Fef1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void fef$unload(MultiblockControllerMachine m,CallbackInfo ci){Fef1Site.untrack(m);}
}
package com.gtl.enhancedcore.mixin.syf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.syf.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Syf1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void syf$load(MultiblockControllerMachine m,CallbackInfo ci){Syf1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void syf$unload(MultiblockControllerMachine m,CallbackInfo ci){Syf1Site.untrack(m);}
}
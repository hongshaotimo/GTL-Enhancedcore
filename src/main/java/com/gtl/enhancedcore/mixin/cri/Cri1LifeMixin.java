package com.gtl.enhancedcore.mixin.cri;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cri.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Cri1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void cri$load(MultiblockControllerMachine m,CallbackInfo ci){Cri1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void cri$unload(MultiblockControllerMachine m,CallbackInfo ci){Cri1Site.untrack(m);}
}
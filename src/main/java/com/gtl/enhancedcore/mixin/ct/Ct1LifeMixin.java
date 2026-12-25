package com.gtl.enhancedcore.mixin.ct;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.ct.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Ct1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void ct$load(MultiblockControllerMachine m,CallbackInfo ci){Ct1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void ct$unload(MultiblockControllerMachine m,CallbackInfo ci){Ct1Site.untrack(m);}
}
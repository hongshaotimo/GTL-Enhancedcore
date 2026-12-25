package com.gtl.enhancedcore.mixin.lcp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lcp.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Lcp1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void lcp$load(MultiblockControllerMachine m,CallbackInfo ci){Lcp1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void lcp$unload(MultiblockControllerMachine m,CallbackInfo ci){Lcp1Site.untrack(m);}
}
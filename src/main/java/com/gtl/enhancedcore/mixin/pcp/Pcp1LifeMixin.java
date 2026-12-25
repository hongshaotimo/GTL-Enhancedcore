package com.gtl.enhancedcore.mixin.pcp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.pcp.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Pcp1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void pcp$load(MultiblockControllerMachine m,CallbackInfo ci){Pcp1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void pcp$unload(MultiblockControllerMachine m,CallbackInfo ci){Pcp1Site.untrack(m);}
}
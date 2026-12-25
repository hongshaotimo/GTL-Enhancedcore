package com.gtl.enhancedcore.mixin.vcm;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.vcm.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Vcm1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void vcm$load(MultiblockControllerMachine m,CallbackInfo ci){Vcm1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void vcm$unload(MultiblockControllerMachine m,CallbackInfo ci){Vcm1Site.untrack(m);}
}
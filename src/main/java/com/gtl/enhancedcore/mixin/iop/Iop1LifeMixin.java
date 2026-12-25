package com.gtl.enhancedcore.mixin.iop;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.iop.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Iop1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void iop$load(MultiblockControllerMachine m,CallbackInfo ci){Iop1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void iop$unload(MultiblockControllerMachine m,CallbackInfo ci){Iop1Site.untrack(m);}
}
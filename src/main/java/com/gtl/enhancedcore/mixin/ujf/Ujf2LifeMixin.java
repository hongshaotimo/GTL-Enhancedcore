package com.gtl.enhancedcore.mixin.ujf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.ujf.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Ujf2LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void ujf$load(MultiblockControllerMachine m,CallbackInfo ci){Ujf2Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void ujf$unload(MultiblockControllerMachine m,CallbackInfo ci){Ujf2Site.untrack(m);}
}
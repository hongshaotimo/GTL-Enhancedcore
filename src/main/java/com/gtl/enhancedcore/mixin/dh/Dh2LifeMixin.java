package com.gtl.enhancedcore.mixin.dh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dh.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Dh2LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void dh$load(MultiblockControllerMachine m,CallbackInfo ci){Dh2Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void dh$unload(MultiblockControllerMachine m,CallbackInfo ci){Dh2Site.untrack(m);}
}
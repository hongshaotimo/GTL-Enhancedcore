package com.gtl.enhancedcore.mixin.asc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.asc.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Asc1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void asc$load(MultiblockControllerMachine m,CallbackInfo ci){Asc1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void asc$unload(MultiblockControllerMachine m,CallbackInfo ci){Asc1Site.untrack(m);}
}
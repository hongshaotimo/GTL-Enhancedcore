package com.gtl.enhancedcore.mixin.aec;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aec.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Aec1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void aec$load(MultiblockControllerMachine m,CallbackInfo ci){Aec1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void aec$unload(MultiblockControllerMachine m,CallbackInfo ci){Aec1Site.untrack(m);}
}
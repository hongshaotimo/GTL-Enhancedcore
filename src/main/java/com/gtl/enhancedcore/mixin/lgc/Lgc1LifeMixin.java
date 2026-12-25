package com.gtl.enhancedcore.mixin.lgc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lgc.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Lgc1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void lgc$load(MultiblockControllerMachine m,CallbackInfo ci){Lgc1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void lgc$unload(MultiblockControllerMachine m,CallbackInfo ci){Lgc1Site.untrack(m);}
}
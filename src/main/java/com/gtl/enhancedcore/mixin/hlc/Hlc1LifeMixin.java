package com.gtl.enhancedcore.mixin.hlc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hlc.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Hlc1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void hlc$load(MultiblockControllerMachine m,CallbackInfo ci){Hlc1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void hlc$unload(MultiblockControllerMachine m,CallbackInfo ci){Hlc1Site.untrack(m);}
}
package com.gtl.enhancedcore.mixin.acv;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.acv.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Acv1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void acv$load(MultiblockControllerMachine m,CallbackInfo ci){Acv1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void acv$unload(MultiblockControllerMachine m,CallbackInfo ci){Acv1Site.untrack(m);}
}
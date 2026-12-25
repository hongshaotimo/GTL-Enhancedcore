package com.gtl.enhancedcore.mixin.icv;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.icv.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Icv1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void icv$load(MultiblockControllerMachine m,CallbackInfo ci){Icv1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void icv$unload(MultiblockControllerMachine m,CallbackInfo ci){Icv1Site.untrack(m);}
}
package com.gtl.enhancedcore.mixin.mfh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mfh.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mfh1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mfh$load(MultiblockControllerMachine m,CallbackInfo ci){Mfh1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mfh$unload(MultiblockControllerMachine m,CallbackInfo ci){Mfh1Site.untrack(m);}
}
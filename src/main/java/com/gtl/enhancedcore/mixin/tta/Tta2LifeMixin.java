package com.gtl.enhancedcore.mixin.tta;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.tta.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Tta2LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void tta$load(MultiblockControllerMachine m,CallbackInfo ci){Tta2Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void tta$unload(MultiblockControllerMachine m,CallbackInfo ci){Tta2Site.untrack(m);}
}
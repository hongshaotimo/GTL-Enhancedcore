package com.gtl.enhancedcore.mixin.mcn;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mcn.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mcn1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mcn$load(MultiblockControllerMachine m,CallbackInfo ci){Mcn1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mcn$unload(MultiblockControllerMachine m,CallbackInfo ci){Mcn1Site.untrack(m);}
}
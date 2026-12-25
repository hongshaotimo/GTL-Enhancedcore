package com.gtl.enhancedcore.mixin.mlf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mlf.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mlf1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mlf$load(MultiblockControllerMachine m,CallbackInfo ci){Mlf1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mlf$unload(MultiblockControllerMachine m,CallbackInfo ci){Mlf1Site.untrack(m);}
}
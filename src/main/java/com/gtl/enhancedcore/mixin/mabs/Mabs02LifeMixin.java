package com.gtl.enhancedcore.mixin.mabs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mabs.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mabs02LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mabs$load(MultiblockControllerMachine m,CallbackInfo ci){Mabs02Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mabs$unload(MultiblockControllerMachine m,CallbackInfo ci){Mabs02Site.untrack(m);}
}
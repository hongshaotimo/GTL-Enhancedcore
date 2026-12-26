package com.gtl.enhancedcore.mixin.mga;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.mga.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Mga1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void mga$load(MultiblockControllerMachine m,CallbackInfo ci){Mga1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void mga$unload(MultiblockControllerMachine m,CallbackInfo ci){Mga1Site.untrack(m);}
}
package com.gtl.enhancedcore.mixin.hs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hs.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Hs3LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void hs$load(MultiblockControllerMachine m,CallbackInfo ci){Hs3Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void hs$unload(MultiblockControllerMachine m,CallbackInfo ci){Hs3Site.untrack(m);}
}
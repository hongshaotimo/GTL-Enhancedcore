package com.gtl.enhancedcore.mixin.aal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.aal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Aal1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void aal$load(MultiblockControllerMachine m,CallbackInfo ci){Aal1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void aal$unload(MultiblockControllerMachine m,CallbackInfo ci){Aal1Site.untrack(m);}
}
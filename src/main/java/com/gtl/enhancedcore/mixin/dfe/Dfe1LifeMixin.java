package com.gtl.enhancedcore.mixin.dfe;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.dfe.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Dfe1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void dfe$load(MultiblockControllerMachine m,CallbackInfo ci){Dfe1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void dfe$unload(MultiblockControllerMachine m,CallbackInfo ci){Dfe1Site.untrack(m);}
}
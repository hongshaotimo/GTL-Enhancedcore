package com.gtl.enhancedcore.mixin.are;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.are.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Are1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void are$load(MultiblockControllerMachine m,CallbackInfo ci){Are1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void are$unload(MultiblockControllerMachine m,CallbackInfo ci){Are1Site.untrack(m);}
}
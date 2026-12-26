package com.gtl.enhancedcore.mixin.elp;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.elp.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Elp1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void elp$load(MultiblockControllerMachine m,CallbackInfo ci){Elp1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void elp$unload(MultiblockControllerMachine m,CallbackInfo ci){Elp1Site.untrack(m);}
}
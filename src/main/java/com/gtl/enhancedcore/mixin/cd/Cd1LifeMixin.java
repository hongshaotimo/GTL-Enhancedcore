package com.gtl.enhancedcore.mixin.cd;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cd.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Cd1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void cd$load(MultiblockControllerMachine m,CallbackInfo ci){Cd1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void cd$unload(MultiblockControllerMachine m,CallbackInfo ci){Cd1Site.untrack(m);}
}
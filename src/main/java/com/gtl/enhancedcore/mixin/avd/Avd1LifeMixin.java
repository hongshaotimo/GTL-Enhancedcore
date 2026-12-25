package com.gtl.enhancedcore.mixin.avd;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.avd.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Avd1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void avd$load(MultiblockControllerMachine m,CallbackInfo ci){Avd1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void avd$unload(MultiblockControllerMachine m,CallbackInfo ci){Avd1Site.untrack(m);}
}
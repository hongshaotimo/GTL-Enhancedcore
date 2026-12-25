package com.gtl.enhancedcore.mixin.lic;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.lic.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Lic1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void lic$load(MultiblockControllerMachine m,CallbackInfo ci){Lic1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void lic$unload(MultiblockControllerMachine m,CallbackInfo ci){Lic1Site.untrack(m);}
}
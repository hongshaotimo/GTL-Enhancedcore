package com.gtl.enhancedcore.mixin.sbs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sbs.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Sbs1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void sbs$load(MultiblockControllerMachine m,CallbackInfo ci){Sbs1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void sbs$unload(MultiblockControllerMachine m,CallbackInfo ci){Sbs1Site.untrack(m);}
}
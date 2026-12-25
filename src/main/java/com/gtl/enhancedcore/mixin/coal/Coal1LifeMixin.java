package com.gtl.enhancedcore.mixin.coal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.coal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Coal1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void coal$load(MultiblockControllerMachine m,CallbackInfo ci){Coal1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void coal$unload(MultiblockControllerMachine m,CallbackInfo ci){Coal1Site.untrack(m);}
}
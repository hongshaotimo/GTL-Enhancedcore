package com.gtl.enhancedcore.mixin.cal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.cal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Cal1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void cal$load(MultiblockControllerMachine m,CallbackInfo ci){Cal1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void cal$unload(MultiblockControllerMachine m,CallbackInfo ci){Cal1Site.untrack(m);}
}
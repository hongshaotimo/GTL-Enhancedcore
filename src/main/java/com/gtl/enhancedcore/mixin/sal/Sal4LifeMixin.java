package com.gtl.enhancedcore.mixin.sal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.sal.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Sal4LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void sal$load(MultiblockControllerMachine m,CallbackInfo ci){Sal4Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void sal$unload(MultiblockControllerMachine m,CallbackInfo ci){Sal4Site.untrack(m);}
}
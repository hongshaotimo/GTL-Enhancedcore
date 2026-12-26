package com.gtl.enhancedcore.mixin.led;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.led.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Led1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void led$load(MultiblockControllerMachine m,CallbackInfo ci){Led1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void led$unload(MultiblockControllerMachine m,CallbackInfo ci){Led1Site.untrack(m);}
}
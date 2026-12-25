package com.gtl.enhancedcore.mixin.hfbr;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.hfbr.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Hfbr1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void hfbr$load(MultiblockControllerMachine m,CallbackInfo ci){Hfbr1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void hfbr$unload(MultiblockControllerMachine m,CallbackInfo ci){Hfbr1Site.untrack(m);}
}
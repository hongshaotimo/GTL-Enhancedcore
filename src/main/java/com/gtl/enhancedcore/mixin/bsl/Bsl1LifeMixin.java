package com.gtl.enhancedcore.mixin.bsl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.bsl.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Bsl1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void bsl$load(MultiblockControllerMachine m,CallbackInfo ci){Bsl1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void bsl$unload(MultiblockControllerMachine m,CallbackInfo ci){Bsl1Site.untrack(m);}
}
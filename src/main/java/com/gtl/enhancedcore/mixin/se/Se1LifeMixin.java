package com.gtl.enhancedcore.mixin.se;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.se.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Se1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void se$load(MultiblockControllerMachine m,CallbackInfo ci){Se1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void se$unload(MultiblockControllerMachine m,CallbackInfo ci){Se1Site.untrack(m);}
}
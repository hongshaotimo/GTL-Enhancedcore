package com.gtl.enhancedcore.mixin.asl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.asl.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Asl1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void asl$load(MultiblockControllerMachine m,CallbackInfo ci){Asl1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void asl$unload(MultiblockControllerMachine m,CallbackInfo ci){Asl1Site.untrack(m);}
}
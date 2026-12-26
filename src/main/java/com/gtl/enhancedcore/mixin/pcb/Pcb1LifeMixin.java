package com.gtl.enhancedcore.mixin.pcb;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.gtl.enhancedcore.common.pcb.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
@Mixin(value=com.gtl.enhancedcore.common.structure.DraconicVolumes.class,remap=false)
public abstract class Pcb1LifeMixin {
    @Inject(method="track",at=@At("HEAD")) private void pcb$load(MultiblockControllerMachine m,CallbackInfo ci){Pcb1Site.track(m);}
    @Inject(method="untrack",at=@At("HEAD")) private void pcb$unload(MultiblockControllerMachine m,CallbackInfo ci){Pcb1Site.untrack(m);}
}
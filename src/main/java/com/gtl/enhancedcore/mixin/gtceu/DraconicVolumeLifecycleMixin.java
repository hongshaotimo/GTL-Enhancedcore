package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MultiblockControllerMachine.class, remap = false)
public abstract class DraconicVolumeLifecycleMixin {
    @Inject(method = "onLoad", at = @At("RETURN"))
    private void enhancedcore$loadDraconic(CallbackInfo ci) {
        var machine = (MultiblockControllerMachine) (Object) this;
        DraconicVolumes.of(machine.getLevel()).track(machine);
    }

    @Inject(method = "onUnload", at = @At("HEAD"))
    private void enhancedcore$unloadDraconic(CallbackInfo ci) {
        var machine = (MultiblockControllerMachine) (Object) this;
        DraconicVolumes.of(machine.getLevel()).untrack(machine);
    }
}

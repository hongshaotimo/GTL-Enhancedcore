package com.gtl.enhancedcore.mixin.faulthistory;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.faulthistory.FaultSignals;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorkableMultiblockMachine.class, remap = false)
public abstract class ControllerFaultMixin {
    @Shadow private int activeRecipeType;
    @Unique private int fault$oldMode;
    @Inject(method = "setActiveRecipeType", at = @At("HEAD"))
    private void fault$priorMode(int value, CallbackInfo ci) {
        fault$oldMode = activeRecipeType;
    }
    @Inject(method = "setActiveRecipeType", at = @At("RETURN"))
    private void fault$mode(int value, CallbackInfo ci) {
        if (fault$oldMode != activeRecipeType)
            FaultSignals.modeChanged((WorkableMultiblockMachine)(Object)this, fault$oldMode, activeRecipeType);
    }
    @Inject(method = "onStructureFormed", at = @At("TAIL"))
    private void fault$formed(CallbackInfo ci) {
        FaultSignals.structure((WorkableMultiblockMachine)(Object)this, true, false);
    }
    @Inject(method = "onStructureInvalid", at = @At("HEAD"))
    private void fault$invalid(CallbackInfo ci) {
        FaultSignals.structure((WorkableMultiblockMachine)(Object)this, false, false);
    }
    @Inject(method = "onPartUnload", at = @At("HEAD"))
    private void fault$part(CallbackInfo ci) {
        FaultSignals.structure((WorkableMultiblockMachine)(Object)this, false, true);
    }
    @Inject(method = "onUnload", at = @At("HEAD"))
    private void fault$leave(CallbackInfo ci) {
        FaultSignals.detached((WorkableMultiblockMachine)(Object)this);
    }
}

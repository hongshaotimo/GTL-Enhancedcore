package com.gtl.enhancedcore.mixin.faulthistory;

import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.common.cover.MachineControllerCover;
import com.gtl.enhancedcore.common.faulthistory.FaultSignals;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Tag only changes made by the actual redstone cover. Never infer an operator from a disabled switch. */
@Mixin(value = MachineControllerCover.class, remap = false, priority = 850)
public abstract class ControlFaultMixin {
    @WrapOperation(method = {"updateInput", "resetCurrentControllable"}, at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/capability/IControllable;setWorkingEnabled(Z)V"), require = 2)
    private void fault$fromCover(IControllable target, boolean enabled, Operation<Void> original) {
        Object prior = FaultSignals.controlSource(target);
        try {
            original.call(target, enabled);
        } finally {
            FaultSignals.controlSource(prior);
        }
    }
}

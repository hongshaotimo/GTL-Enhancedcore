package com.gtl.enhancedcore.mixin.machineaudio;

import com.gregtechceu.gtceu.common.machine.storage.CreativeComputationProviderMachine;
import com.gtl.enhancedcore.common.machine.MachineActivity;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CreativeComputationProviderMachine.class, remap = false)
public abstract class ComputationAudioMixin implements MachineActivity {
    @Shadow private int lastRequestedCWUt;
    @Unique @DescSynced private boolean enhanced$computing;

    @Inject(method = {"updateComputationTick", "updateComputationSubscription"}, at = @At("TAIL"), require = 2, allow = 2)
    private void enhanced$load(CallbackInfo ci) {
        enhanced$computing = lastRequestedCWUt > 0;
    }

    @Override public boolean enhanced$running() {
        return enhanced$computing;
    }
}

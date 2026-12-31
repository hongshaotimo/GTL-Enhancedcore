package com.gtl.enhancedcore.mixin.machineaudio;

import com.gregtechceu.gtceu.common.machine.electric.BlockBreakerMachine;
import com.gtl.enhancedcore.common.machine.MachineActivity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = BlockBreakerMachine.class, remap = false)
public abstract class BreakerAudioMixin implements MachineActivity {
    @Shadow private int blockBreakProgress;
    @Shadow public abstract boolean isWorkingEnabled();

    @Override public boolean enhanced$running() {
        return blockBreakProgress > 0 && isWorkingEnabled();
    }
}

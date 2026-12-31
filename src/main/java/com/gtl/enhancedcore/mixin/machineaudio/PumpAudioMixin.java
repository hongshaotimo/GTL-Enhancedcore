package com.gtl.enhancedcore.mixin.machineaudio;

import com.gregtechceu.gtceu.common.machine.electric.PumpMachine;
import com.gtl.enhancedcore.common.machine.MachineActivity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PumpMachine.class, remap = false)
public abstract class PumpAudioMixin implements MachineActivity {
    @Unique @DescSynced private long enhanced$flowUntil;

    @ModifyExpressionValue(method = "tryPumpFirstBlock", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/machine/trait/NotifiableEnergyContainer;changeEnergy(J)J"),
            require = 1, allow = 1)
    private long enhanced$pumped(long delta) {
        if (delta < 0) {
            var pump = (PumpMachine) (Object) this;
            int interval = 80 >> (pump.getTier() - 1);
            enhanced$flowUntil = pump.getLevel().getGameTime() + interval + 4;
        }
        return delta;
    }

    @Override public boolean enhanced$running() {
        return enhanced$flowUntil > ((PumpMachine) (Object) this).getLevel().getGameTime();
    }
}

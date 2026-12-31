package com.gtl.enhancedcore.mixin.machineaudio;

import com.gtl.enhancedcore.common.machine.MachineActivity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import org.gtlcore.gtlcore.common.machine.generator.WirelessChargingStationMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WirelessChargingStationMachine.class, remap = false)
public abstract class ChargerAudioMixin implements MachineActivity {
    @Unique @DescSynced private long enhanced$chargingUntil;

    @ModifyExpressionValue(method = "apply", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/capability/IElectricItem;charge(JIZZ)J"), require = 1, allow = 1)
    private long enhanced$charged(long delivered) {
        if (delivered > 0)
            enhanced$chargingUntil = ((WirelessChargingStationMachine) (Object) this).getLevel().getGameTime() + 14;
        return delivered;
    }

    @ModifyExpressionValue(method = "apply", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/energy/IEnergyStorage;receiveEnergy(IZ)I"), require = 1, allow = 1)
    private int enhanced$received(int delivered) {
        if (delivered > 0)
            enhanced$chargingUntil = ((WirelessChargingStationMachine) (Object) this).getLevel().getGameTime() + 14;
        return delivered;
    }

    @Override public boolean enhanced$running() {
        return enhanced$chargingUntil > ((WirelessChargingStationMachine) (Object) this).getLevel().getGameTime();
    }
}

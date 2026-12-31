package com.gtl.enhancedcore.mixin.grid;

import com.gtl.enhancedcore.common.grid.GridGuard;
import java.util.UUID;
import org.gtlcore.gtlcore.common.machine.generator.WirelessChargingStationMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = WirelessChargingStationMachine.class, remap = false)
public interface StationOwnerMixin extends GridGuard.DirectOwner {
    @Override @Invoker("ownerId") UUID enhanced$debitedOwner();
}

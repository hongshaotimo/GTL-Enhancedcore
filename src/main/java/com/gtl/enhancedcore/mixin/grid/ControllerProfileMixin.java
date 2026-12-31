package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.grid.GridProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = {MultiblockControllerMachine.class, com.gtl.enhancedcore.common.machine.WirelessChargerMachine.class,
        org.gtlcore.gtlcore.common.machine.generator.WirelessChargingStationMachine.class}, remap = false)
public abstract class ControllerProfileMixin implements GridProfile.Host {
    @Unique private GridProfile enhanced$profile;
    @Override public GridProfile enhanced$grid() {
        if (enhanced$profile == null) enhanced$profile = new GridProfile();
        return enhanced$profile;
    }
}

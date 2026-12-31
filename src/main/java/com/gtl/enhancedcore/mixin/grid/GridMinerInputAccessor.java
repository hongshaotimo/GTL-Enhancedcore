package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.misc.EnergyContainerList;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.LargeMinerMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Preserve the machine's native input membership and refresh only its cached voltage. */
@Mixin(value = LargeMinerMachine.class, remap = false)
public interface GridMinerInputAccessor {
    @Accessor("energyContainer")
    void enhancedcore$minerInput(EnergyContainerList value);
    @Accessor("energyContainer")
    EnergyContainerList enhancedcore$minerInput();
}

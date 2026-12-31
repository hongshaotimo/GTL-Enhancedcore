package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.misc.EnergyContainerList;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Preserve the machine's native input membership and refresh only its cached voltage. */
@Mixin(value = CleanroomMachine.class, remap = false)
public interface GridCleanroomInputAccessor {
    @Accessor("inputEnergyContainers")
    void enhancedcore$cleanroomInput(EnergyContainerList value);
}

package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.misc.EnergyContainerList;
import com.gregtechceu.gtceu.utils.GTUtil;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.LargeMinerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;
import com.gtl.enhancedcore.common.recipe.EnergyContainerListView;
import com.gtl.enhancedcore.common.grid.GridGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Rebuild the native voltage cache, without invalidating a formed machine or its paid jobs. */
@Mixin(value = WorkableElectricMultiblockMachine.class, remap = false)
public abstract class GridElectricalMixin implements GridGuard.Electrical {
    @Shadow protected EnergyContainerList energyContainer;
    @Shadow protected int tier;

    @Override public void enhanced$refreshVoltage() {
        var machine = (WorkableElectricMultiblockMachine)(Object)this;
        if (!machine.isFormed()) return;
        energyContainer = machine.getEnergyContainer();
        // These upstream machines have a second native input aggregate (independent of the
        // WorkableElectric cache). Re-fold the exact same admitted handlers, not arbitrary parts.
        if (machine instanceof LargeMinerMachine miner) {
            var access = (GridMinerInputAccessor) miner;
            var old = access.enhancedcore$minerInput();
            if (old != null) {
                var refreshed = new EnergyContainerList(((EnergyContainerListView) old).enhancedcore$energyContainers());
                access.enhancedcore$minerInput(refreshed);
                int voltageTier = GTUtil.getTierByVoltage(refreshed.getInputVoltage());
                miner.getRecipeLogic().setVoltageTier(voltageTier);
                miner.getRecipeLogic().setOverclockAmount(Math.max(1, voltageTier - miner.getTier()));
            }
        } else if (machine instanceof CleanroomMachine room) {
            var old = room.getInputEnergyContainers();
            if (old != null) {
                var refreshed = new EnergyContainerList(((EnergyContainerListView) old).enhancedcore$energyContainers());
                ((GridCleanroomInputAccessor) room).enhancedcore$cleanroomInput(refreshed);
                room.getRecipeLogic().setEnergyContainer(refreshed);
            }
        }
        tier = GTUtil.getFloorTierByVoltage(machine.getMaxVoltage());
    }
}

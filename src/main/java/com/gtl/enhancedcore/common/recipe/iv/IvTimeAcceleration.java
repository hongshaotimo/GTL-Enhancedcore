package com.gtl.enhancedcore.common.recipe.iv;

import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtladd.gtladditions.api.machine.logic.chemical.ExoticChemicalRecipeLogic;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import java.math.BigInteger;
import java.util.UUID;

/** The wireless bottle pays its surcharge separately from the order's ordinary work cost. */
public final class IvTimeAcceleration {
    private IvTimeAcceleration() {}

    public static boolean accelerate(RecipeLogic logic, UUID player) {
        // The complex coordinator has no executable batch; only its units own orders.
        if (logic instanceof ExoticChemicalRecipeLogic || logic.getMachine().isRemote() || !IvMachineScope.crossRecipeEnabled(logic.getMachine())
                || !logic.isWorkingEnabled() || !logic.isWorking()) return false;
        int steps = IvTimeAccelerationBudget.steps(logic.getDuration(), logic.getProgress());
        GridFlow.Receipt[] fee = {null};
        try (var scope = GridFlow.enter(logic.getMachine())) {
            return IvTimeAccelerationBudget.run(steps, () -> cost(logic),
                amount -> (fee[0] = new GridFlow.Receipt()).pay(() -> WirelessEnergyManager.addEUToGlobalEnergyMap(player, amount.negate(), logic.getMachine())),
                amount -> fee[0].refund(() -> WirelessEnergyManager.addEUToGlobalEnergyMap(player, amount, logic.getMachine())),
                () -> logic instanceof IvRecipeLogic own ? own.accelerateTick()
                        : logic instanceof IvNativeAccess nativeAccess && nativeAccess.iv$engine().accelerateTick());
        }
    }

    private static BigInteger cost(RecipeLogic logic) {
        if (!logic.isWorking() || !(logic.getMachine() instanceof WorkableElectricMultiblockMachine machine))
            return BigInteger.ZERO;
        BigInteger eut = BigInteger.ZERO;
        // Stellar and native wireless orders expose clipped or zero physical EU/t; use their wide ledger.
        for (var buffer : IvBuffers.collect(machine)) {
            var state = IvBuffers.state(buffer);
            if (state == null) continue;
            for (var job : state.jobs) {
                if (job.active() && !job.halted)
                    eut = eut.add((job.ivGalaxy ? job.ivGalaxyEUt
                            : job.nativeWireless ? job.nativeWirelessEUt : BigInteger.valueOf(job.eut))
                            .max(BigInteger.ZERO));
            }
        }
        return eut.multiply(BigInteger.valueOf(8));
    }
}

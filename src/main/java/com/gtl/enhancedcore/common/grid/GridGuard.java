package com.gtl.enhancedcore.common.grid;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gtl.enhancedcore.common.machine.WirelessChargerMachine;
import com.gtl.enhancedcore.common.machine.galaxy.*;
import com.gtl.enhancedcore.common.recipe.GridEnergyInputs;
import com.gtladd.gtladditions.api.machine.IWirelessElectricMultiblockMachine;
import com.gtladd.gtladditions.api.machine.trait.IWirelessNetworkEnergyHandler;
import com.gtladd.gtladditions.api.machine.wireless.GTLAddWirelessWorkableElectricMultipleRecipesMachine;
import com.gtladd.gtladditions.api.recipe.IWirelessGTRecipe;
import com.gtladd.gtladditions.common.machine.multiblock.part.WirelessEnergyNetworkTerminalPartMachineBase;
import java.math.BigInteger;
import java.util.UUID;

/** Admission checks only. Never modify parallel, voltage, timing or recipe data to meet the floor. */
public final class GridGuard {
    private GridGuard() {}
    public interface DirectOwner { UUID enhanced$debitedOwner(); }
    public interface Electrical { void enhanced$refreshVoltage(); }
    public static boolean active(MetaMachine machine) {
        return GridFlow.installed && machine instanceof GridProfile.Host h && h.enhanced$grid().enabled && !machine.isRemote();
    }

    static UUID wirelessOwner(MetaMachine machine, IWirelessNetworkEnergyHandler handler) {
        if (handler instanceof GalaxyWirelessEnergyHandler && machine instanceof WorkableElectricMultiblockMachine electric) {
            var station = GalaxyLinks.linkedStation(electric);
            if (station != null) return station.getUserId();
        }
        if (handler instanceof MachineTrait trait && trait.getMachine() instanceof WirelessEnergyNetworkTerminalPartMachineBase port)
            return port.getUUID();
        if (machine instanceof GTLAddWirelessWorkableElectricMultipleRecipesMachine self) return self.getUuid();
        if (machine instanceof StellarVortexSpaceStationMachine station) return station.getUserId();
        if (machine instanceof WirelessChargerMachine charger) return charger.getUserId();
        return null;
    }

    static boolean sharedInput(MetaMachine machine) {
        if (!(machine instanceof WorkableElectricMultiblockMachine electric)) return false;
        for (var input : GridEnergyInputs.energyInputs(electric))
            if (input instanceof MachineTrait trait && trait.getMachine() instanceof GridAccess.Positions positions
                    && positions.enhanced$controllers().size() > 1
                    && (input instanceof com.gtl.enhancedcore.common.recipe.GridEnergyRecipeInput
                    || trait.getMachine() instanceof com.hepdd.gtmthings.api.capability.IBindable)) return true;
        return false;
    }

    static UUID configuredOwner(MetaMachine machine) {
        if (machine instanceof DirectOwner direct) return direct.enhanced$debitedOwner();
        if (machine instanceof com.gtl.enhancedcore.common.machine.ore.OreCenterMachine center) {
            var ore = com.gtl.enhancedcore.common.machine.ore.OreGridAccess.source(center);
            if (ore != null) return ore;
        }
        var owner = wirelessOwner(machine, machine instanceof IWirelessElectricMultiblockMachine w
                ? w.getWirelessNetworkEnergyHandler() : null);
        if (owner == null && machine instanceof WorkableElectricMultiblockMachine electric) {
            var source = GridEnergyInputs.find(electric);
            if (source != null) owner = source.gridEnergyOwner();
            else {
                // GTMThings buffer hatches charge autonomously. A single physical grid is
                // identifiable before the first fill. Do not synthesize a combined balance.
                for (var input : GridEnergyInputs.energyInputs(electric)) {
                    if (input instanceof com.gtl.enhancedcore.common.recipe.GridEnergyRecipeInput
                            || !(input instanceof MachineTrait trait)
                            || !(trait.getMachine() instanceof com.hepdd.gtmthings.api.capability.IBindable part)
                            || part.getUUID() == null || input.getInputVoltage() <= 0) continue;
                    if (owner != null && !owner.equals(part.getUUID())) return null;
                    owner = part.getUUID();
                }
            }
        }
        return owner;
    }

    public static boolean ready(MetaMachine machine, IWirelessNetworkEnergyHandler wireless, BigInteger cost) {
        if (!active(machine) || cost.signum() <= 0) return true;
        if (wireless != null) return GridFlow.preflight(machine, wirelessOwner(machine, wireless), cost);
        if (machine instanceof WorkableElectricMultiblockMachine electric) {
            var grid = GridEnergyInputs.find(electric);
            if (grid != null) return GridFlow.preflight(machine, grid.gridEnergyOwner(), cost);
        }
        return true;
    }

    public static boolean recipe(MetaMachine machine, GTRecipe recipe) {
        if (!active(machine) || recipe == null) return true;
        boolean allowed = checkRecipe(machine, recipe);
        if (!allowed) com.gtl.enhancedcore.common.faulthistory.FaultSignals.admission(machine, recipe);
        return allowed;
    }

    private static boolean checkRecipe(MetaMachine machine, GTRecipe recipe) {
        if (recipe.data.contains(GalaxyPower.EU_TAG) && machine instanceof WorkableElectricMultiblockMachine electric)
            return ready(machine, GalaxyWirelessEnergyHandler.forMachine(electric), GalaxyPower.payment(recipe));
        if (recipe instanceof IWirelessGTRecipe wide && machine instanceof IWirelessElectricMultiblockMachine wireless) {
            var signed = wide.getWirelessEuTickInputs();
            return signed == null || signed.signum() >= 0 || ready(machine, wireless.getWirelessNetworkEnergyHandler(), signed.negate());
        }
        return ready(machine, null, BigInteger.valueOf(RecipeHelper.getInputEUt(recipe)));
    }
}

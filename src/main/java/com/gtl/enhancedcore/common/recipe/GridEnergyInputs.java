package com.gtl.enhancedcore.common.recipe;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.math.BigInteger;
import java.util.List;

/** Connects controllers which pay EU directly to the same grid source used by recipe handlers. */
public final class GridEnergyInputs {
    private GridEnergyInputs() {}

    public static GridEnergyRecipeInput find(WorkableElectricMultiblockMachine machine) {
        return flatten(machine).bestGrid();
    }

    public static List<IEnergyContainer> energyInputs(WorkableElectricMultiblockMachine machine) {
        return flatten(machine).leaves();
    }

    /** Capture this query only. Callbacks and previous payments can change the next query. */
    private static Inputs flatten(WorkableElectricMultiblockMachine machine) {
        var result = new Inputs();
        var in = machine.getCapabilitiesProxy().get(IO.IN, EURecipeCapability.CAP);
        if (in != null) for (var handler : in) result.collect(handler);
        var both = machine.getCapabilitiesProxy().get(IO.BOTH, EURecipeCapability.CAP);
        if (both != null) for (var handler : both) result.collect(handler);
        return result;
    }

    public static GridEnergyRecipeInput findIn(Iterable<?> handlers) {
        var result = new Inputs();
        for (Object handler : handlers) result.collect(handler);
        return result.bestGrid();
    }

    /** Per call, including reentrant calls. Finish traversing proxies before any account callbacks. */
    private static final class Inputs {
        private IEnergyContainer first;
        private List<IEnergyContainer> multiple;
        private IdentityHashMap<Object, Boolean> seen;

        private void collect(Object handler) {
            if (handler == null || handler == first) return;
            // A single ordinary leaf (even repeated in IN and BOTH) needs no list or visited table.
            if (handler instanceof EnergyContainerListView aggregate) {
                if (!visit(handler)) return;
                for (IEnergyContainer child : aggregate.enhancedcore$energyContainers()) collect(child);
            } else if (handler instanceof IEnergyContainer energy) {
                if (first == null) { first = energy; return; }
                if (!visit(handler)) return;
                if (multiple == null) {
                    multiple = new ArrayList<>(4);
                    multiple.add(first);
                }
                multiple.add(energy);
            }
        }

        private boolean visit(Object handler) {
            if (seen == null) seen = new IdentityHashMap<>(4);
            return seen.put(handler, Boolean.TRUE) == null;
        }

        private List<IEnergyContainer> leaves() {
            if (multiple != null) return List.copyOf(multiple);
            return first == null ? List.of() : List.of(first);
        }

        private GridEnergyRecipeInput bestGrid() {
            GridEnergyRecipeInput best = null;
            BigInteger available = BigInteger.ZERO;
            int size = multiple == null ? 1 : multiple.size();
            for (int i = 0; i < size; i++) {
                var input = i == 0 ? first : multiple.get(i);
                if (!(input instanceof GridEnergyRecipeInput grid) || !grid.gridEnergyConnected()) continue;
                BigInteger candidate = grid.gridEnergyAvailable();
                if (best == null || candidate.compareTo(available) > 0
                        || candidate.equals(available) && grid.gridEnergyUnboundedPower() && !best.gridEnergyUnboundedPower()) {
                    best = grid;
                    available = candidate;
                }
            }
            return best;
        }
    }

    public static long stored(WorkableElectricMultiblockMachine machine) {
        var grid = find(machine);
        if (grid != null) return GridRecipePayment.availableAsLong(grid.gridEnergyAvailable());
        var energy = machine.getEnergyContainer();
        return energy == null ? 0 : Math.max(0, energy.getEnergyStored());
    }

    public static long power(IEnergyContainer energy) {
        if (energy instanceof GridEnergyRecipeInput grid && grid.gridEnergyConnected()) return Long.MAX_VALUE;
        return RecipePowerBudget.power(energy.getInputVoltage(), energy.getInputAmperage());
    }

    public static long remove(IEnergyContainer energy, GridEnergyRecipeInput grid, long amount) {
        if (amount == 0) return 0;
        return grid == null ? energy.removeEnergy(amount) : grid.gridEnergyPay(amount) ? amount : 0;
    }

    /** Refund to the captured payment source, even if another hatch now advertises more energy. */
    public static long refund(IEnergyContainer energy, GridEnergyRecipeInput grid, long amount) {
        return grid == null ? energy.addEnergy(amount)
                : grid.gridEnergyTransfer(BigInteger.valueOf(amount)) ? amount : 0;
    }
}

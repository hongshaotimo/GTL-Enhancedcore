package com.gtl.enhancedcore.common.machine.galaxy;

import com.gtl.enhancedcore.common.machine.hatch.ThreadHatches;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockPartControllerPositionsAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

/** Resolve only already-loaded blocks. Links never force-load a dimension or chunk. */
public final class GalaxyLinks {
    public static final int EXTRA_THREADS = 10_000;
    public static final int REQUIRED_ARRAYS = 64;
    private GalaxyLinks() {}
    public static List<IMultiController> controllers(GalaxyConnectionHatch hatch) {
        if (!(hatch.getLevel() instanceof ServerLevel level)) return hatch.getControllers();
        var result = new ArrayList<IMultiController>();
        for (var pos : ((MultiblockPartControllerPositionsAccessor) hatch).enhancedcore$getControllerPositions()) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null && chunk.getBlockEntity(pos) instanceof IMachineBlockEntity holder
                    && holder.getMetaMachine() instanceof IMultiController controller) result.add(controller);
        }
        return result;
    }
    public static boolean allowed(WorkableElectricMultiblockMachine machine) {
        if (machine instanceof com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine nano)
            return nano.terminalOperational() && com.gtl.enhancedcore.common.structure.NanoForgeSeriesPattern.terminalGalaxyConfigured();
        return machine != null && com.gtl.enhancedcore.common.config.GalaxyConnectionConfig.allows(machine.getDefinition().getId());
    }
    public static boolean installed(WorkableElectricMultiblockMachine machine) {
        if (!allowed(machine)) return false;
        for (var part : machine.getParts())
            if (part instanceof GalaxyConnectionHatch h && !h.isSource()) return true;
        return false;
    }
    public static boolean active(WorkableElectricMultiblockMachine machine) {
        if (!allowed(machine) || !machine.isFormed() || !machine.isRecipeLogicAvailable()) return false;
        for (var part : machine.getParts())
            if (part instanceof GalaxyConnectionHatch h && !h.isSource() && h.linkActive()) return true;
        return false;
    }
    public static StellarVortexSpaceStationMachine linkedStation(WorkableElectricMultiblockMachine machine) {
        if (!allowed(machine) || !machine.isFormed() || !machine.isRecipeLogicAvailable()) return null;
        for (var part : machine.getParts()) {
            if (part instanceof GalaxyConnectionHatch h && !h.isSource() && h.linkActive()) {
                var station = h.sourceStation();
                if (station != null) return station;
            }
        }
        return null;
    }
    public static boolean hasThreadModifierHatch(WorkableElectricMultiblockMachine machine) {
        if (machine == null) return false;
        for (var part : machine.getParts())
            if (part instanceof com.gtladd.gtladditions.api.machine.feature.IThreadModifierPart) return true;
        return false;
    }
    public static boolean crossRecipeEnabledByConnection(WorkableElectricMultiblockMachine machine) {
        return active(machine);
    }
    /** Explicit isolation owns its scheduler rather than the native stellar mode. */
    public static boolean temporaryNativeModeAllowed(boolean isolated) {
        return !isolated;
    }
    public static boolean connectionProvidesUnlimitedCapacity(boolean linkActive, boolean hasThreadModifierHatch, int arrays) {
        return linkActive && arrays >= REQUIRED_ARRAYS;
    }
    public static boolean unlimited(WorkableElectricMultiblockMachine machine) {
        var station = linkedStation(machine);
        return station != null && connectionProvidesUnlimitedCapacity(true,
                hasThreadModifierHatch(machine), station.installedArrays());
    }
    public static int connectionThreads(boolean linkActive, boolean hasThreadModifierHatch, int arrays, int original) {
        if (!linkActive) return original;
        return connectionProvidesUnlimitedCapacity(true, hasThreadModifierHatch, arrays) ? Integer.MAX_VALUE
                : (int)Math.min(Integer.MAX_VALUE, (long)original + EXTRA_THREADS);
    }
    public static int threads(WorkableElectricMultiblockMachine machine, int original) {
        original = ThreadHatches.add(machine, original);
        var station = linkedStation(machine);
        return station == null ? original : connectionThreads(true,
                hasThreadModifierHatch(machine), station.installedArrays(), original);
    }
    /** GTLCore's batch trait has 64 native threads plus the actual Omega grant. */
    public static int nativeMultipleRecipeThreads(WorkableElectricMultiblockMachine machine) {
        int nativeThreads = (int)Math.min(Integer.MAX_VALUE, 64L
                + com.gtl.enhancedcore.common.recipe.iv.IvMachineScope.modifierThreads(machine));
        return threads(machine, nativeThreads);
    }
    /** Ordinary traits expose Omega's same-recipe lanes as the native stellar lanes. */
    public static int ordinaryThreads(WorkableElectricMultiblockMachine machine) {
        int nativeThreads = (int)Math.min(Integer.MAX_VALUE, 1L
                + com.gtl.enhancedcore.common.recipe.iv.IvMachineScope.modifierThreads(machine));
        return threads(machine, nativeThreads);
    }
    public static long batchBudget(WorkableElectricMultiblockMachine machine, long original) {
        int bonus = ThreadHatches.extra(machine);
        if (active(machine)) {
            if (unlimited(machine)) return (long)Integer.MAX_VALUE * Integer.MAX_VALUE;
            bonus += EXTRA_THREADS;
        }
        // The fragment stripper uses a per-lane budget, not the ADD getter.
        return original > Long.MAX_VALUE / (bonus + 1L) ? Long.MAX_VALUE : original * (bonus + 1L);
    }
    public static long ordinaryBatchBudget(long original) {
        return original > Long.MAX_VALUE / (EXTRA_THREADS + 1L)
                ? Long.MAX_VALUE : original * (EXTRA_THREADS + 1L);
    }
}

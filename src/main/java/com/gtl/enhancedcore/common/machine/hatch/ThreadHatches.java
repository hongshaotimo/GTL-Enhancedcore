package com.gtl.enhancedcore.common.machine.hatch;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyLinks;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import java.util.function.IntSupplier;

/** Cache the installed part, never its changing network grant. No controller scans on recipe lookup. */
public final class ThreadHatches {
    private ThreadHatches() {}

    public interface Controller {
        IntSupplier enhancedcore$threadHatch();
    }

    public static int extra(Object machine) {
        if (!(machine instanceof Controller controller)) return 0;
        var part = controller.enhancedcore$threadHatch();
        return part == null ? 0 : Math.max(0, part.getAsInt());
    }

    public static int add(Object machine, int original) {
        int extra = extra(machine);
        return extra == 0 ? original : (int) Math.min(Integer.MAX_VALUE, (long) Math.max(1, original) + extra);
    }

    public static boolean localBatch(WorkableElectricMultiblockMachine machine) {
        return extra(machine) > 0 && machine.isFormed() && !IvMachineScope.crossRecipeEnabled(machine)
                && !GalaxyLinks.active(machine);
    }
}

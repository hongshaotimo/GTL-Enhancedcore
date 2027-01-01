package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.Direction;

/** A RotationState.NONE block has no facing property. GT can still match its pattern in four directions. */
public interface FormedFacing {
    String KEY = "gtl_enhancedcore:matched_front";

    Direction enhancedcore$matchedFront();
    void enhancedcore$setMatchedFront(Direction front);

    /** A persisted formed bit can precede the first server pattern match after a reload. */
    static boolean requiresTerminalMatch(MultiblockControllerMachine machine) {
        if (machine.hasFrontFacing()
                || !com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures()) return false;
        var id = machine.getDefinition().getId();
        return id.equals(com.gtl.enhancedcore.common.lgc.Lgc1Site.ID) || id.equals(GateShell.ID)
                || id.equals(CreateAggregation.ID) || id.equals(Syphon1Site.ID);
    }

    /** Unlike a preview, editing these structures requires an actual, committed front. */
    static Direction terminalMatch(MultiblockControllerMachine machine) {
        if (!requiresTerminalMatch(machine)) return of(machine);
        Direction front = machine instanceof FormedFacing f ? f.enhancedcore$matchedFront() : null;
        return front != null && front.getAxis().isHorizontal() ? front : null;
    }

    static Direction of(MultiblockControllerMachine machine) {
        if (machine instanceof FormedFacing facing) {
            Direction front = facing.enhancedcore$matchedFront();
            if (front != null) return front;
        }
        // Directional controllers, and the original north-oriented preview before a world match.
        return machine.getFrontFacing();
    }
}

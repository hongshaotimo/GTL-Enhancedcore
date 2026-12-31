package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.Direction;

/** A RotationState.NONE block has no facing property. GT can still match its pattern in four directions. */
public interface FormedFacing {
    String KEY = "gtl_enhancedcore:matched_front";

    Direction enhancedcore$matchedFront();
    void enhancedcore$setMatchedFront(Direction front);

    static Direction of(MultiblockControllerMachine machine) {
        if (machine instanceof FormedFacing facing) {
            Direction front = facing.enhancedcore$matchedFront();
            if (front != null) return front;
        }
        // Directional controllers, and the original north-oriented preview before a world match.
        return machine.getFrontFacing();
    }
}

package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;

/** WA-1's physical controller. The world and assembled JEI scene draw the field once each. */
public final class MachineFieldRenderer extends WorkableCasingMachineRenderer {
    public MachineFieldRenderer() {
        super(GTCEu.id("block/casings/hpca/high_power_casing"),
                GTCEu.id("block/multiblock/multiblock_workable"));
    }
}

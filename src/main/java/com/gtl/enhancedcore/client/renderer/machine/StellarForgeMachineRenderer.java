package com.gtl.enhancedcore.client.renderer.machine;

import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import net.minecraft.resources.ResourceLocation;

/** Casing only. GiantMachinePass owns the active field and its depth, including under Oculus. */
public final class StellarForgeMachineRenderer extends WorkableCasingMachineRenderer {
    public StellarForgeMachineRenderer() {
        super(new ResourceLocation("gtlcore", "block/molecular_casing"),
                new ResourceLocation("gtceu", "block/multiblock/fusion_reactor"));
    }
}

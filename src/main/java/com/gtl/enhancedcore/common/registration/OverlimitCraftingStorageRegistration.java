package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.machine.OverlimitCraftingStorageRenderer;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import java.util.Map;

public final class OverlimitCraftingStorageRegistration {
    private OverlimitCraftingStorageRegistration() {}

    public static MultiblockMachineDefinition register() {
        return GTLEnhancedcore.REGISTRATE.multiblock("overlimit_crafting_storage", OverlimitCraftingStorageMachine::new)
                .langValue("超限合成存储器")
                .rotationState(RotationState.NONE)
                .allowExtendedFacing(false)
                .allowFlip(false)
                .pattern(def -> StructurePatterns.start("/data/gtl_enhancedcore/structures/overlimit_crafting_storage.pattern.gz")
                        .where('C', Predicates.controller(Predicates.blocks(def.get())))
                        .build())
                .renderer(OverlimitCraftingStorageRenderer::new)
                .tooltipBuilder(MachineTooltips.create("overlimit_crafting_storage", Map.of(
                        "tooltip.gtl_enhancedcore.overlimit_crafting_storage.parallel",
                        new Object[]{OverlimitCraftingStorageMachine.PARALLELISM})))
                .register();
    }
}

package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.machine.OverlimitCraftingStorageRenderer;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.gtl.enhancedcore.common.util.PlayerTooltipStyles;
import com.gtl.enhancedcore.common.util.TooltipPolicy;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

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
                .tooltipBuilder((stack, lines) -> {
                    String key = "tooltip.gtl_enhancedcore.overlimit_crafting_storage";
                    lines.add(Component.translatable(key + ".capacity").withStyle(ChatFormatting.DARK_AQUA));
                    lines.add(Component.translatable(key + ".parallel", OverlimitCraftingStorageMachine.PARALLELISM)
                            .withStyle(ChatFormatting.WHITE));
                    lines.add(Component.translatable(key + ".connection").withStyle(ChatFormatting.WHITE));
                    lines.add(PlayerTooltipStyles.rainbow(TooltipPolicy.CREDIT_KEY));
                })
                .register();
    }
}

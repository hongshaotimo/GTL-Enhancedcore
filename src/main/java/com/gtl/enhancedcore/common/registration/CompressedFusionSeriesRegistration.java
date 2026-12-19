package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FusionReactorMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.structure.CompressedFusionSeriesPattern;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import org.gtlcore.gtlcore.common.block.GTLFusionCasingBlock;

public final class CompressedFusionSeriesRegistration {
    public static final String ID = "compressed_fusion_reactor_series";

    private CompressedFusionSeriesRegistration() {}

    public static MultiblockMachineDefinition register() {
        return GTLEnhancedcore.REGISTRATE.multiblock("compressed_fusion_reactor_series", CompressedFusionSeriesMachine::new)
                .langValue("压缩核聚变反应堆")
                .rotationState(RotationState.ALL)
                .appearanceBlock(() -> GTLFusionCasingBlock.getCasingState(GTValues.LuV))
                .recipeTypes(GTRecipeTypes.FUSION_RECIPES)
                // Preserve the native compressed modifier order. A physical parallel hatch,
                // not the ordinary series' fixed limits, supplies the native parallel amount.
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH,
                        (machine, recipe, params, result) ->
                                machine instanceof CompressedFusionSeriesMachine series && series.operational()
                                        ? FusionReactorMachine.recipeModifier(machine, recipe, params, result) : null)
                .pattern(CompressedFusionSeriesPattern::full)
                .tooltipBuilder(MachineTooltips.create(ID, GTRecipeTypes.FUSION_RECIPES))
                // Base CTM and controller overlay stay a normal block model. The series' separate
                // formed renderer owns the field and effects; do not add the legacy drawn ring.
                .workableCasingRenderer(GTLFusionCasingBlock.getCasingType(GTValues.LuV).getTexture(),
                        GTCEu.id("block/multiblock/fusion_reactor"))
                .register();
    }
}

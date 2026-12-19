package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FusionReactorMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.structure.FusionSeriesPattern;
import com.gtl.enhancedcore.common.util.MachineTooltips;

public final class FusionSeriesRegistration {
    public static final String ID = "fusion_reactor_series";

    private FusionSeriesRegistration() {}

    public static MultiblockMachineDefinition register() {
        return GTLEnhancedcore.REGISTRATE.multiblock("fusion_reactor_series", FusionSeriesMachine::new)
                .langValue("分级聚变反应堆控制电脑")
                .rotationState(RotationState.ALL)
                .appearanceBlock(() -> FusionReactorMachine.getCasingState(GTValues.LuV))
                .recipeTypes(GTRecipeTypes.FUSION_RECIPES)
                // One flat list, just as for the five existing definitions. GTLCore still computes
                // startup heat, EU/t and overclocking; its list tail clips actual parallel to resources.
                .recipeModifiers(GTRecipeModifiers.DEFAULT_ENVIRONMENT_REQUIREMENT,
                        (machine, recipe, params, result) ->
                                machine instanceof FusionSeriesMachine series && series.operational()
                                        ? FusionReactorMachine.recipeModifier(machine, recipe, params, result) : null,
                        (machine, recipe, params, result) -> {
                            if (result != null && machine instanceof FusionSeriesMachine series) {
                                result.setParallel(series.parallelLimit());
                            }
                            return recipe;
                        })
                .pattern(FusionSeriesPattern::full)
                .tooltipBuilder(MachineTooltips.create(ID, GTRecipeTypes.FUSION_RECIPES))
                // Use the normal casing renderer only. The new client pass owns the series visuals;
                // never install the legacy hard-coded torus on this machine.
                .workableCasingRenderer(GTCEu.id("block/casings/fusion/fusion_casing"),
                        GTCEu.id("block/multiblock/fusion_reactor"))
                .register();
    }
}

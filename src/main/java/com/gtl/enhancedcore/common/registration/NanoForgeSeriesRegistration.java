package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.structure.NanoForgeSeriesPattern;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import net.minecraft.resources.ResourceLocation;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

public final class NanoForgeSeriesRegistration {
    private NanoForgeSeriesRegistration() {}
    public static MultiblockMachineDefinition register() {
        String id = NanoForgeSeriesMachine.ID.getPath();
        return GTLEnhancedcore.REGISTRATE.multiblock(id,NanoForgeSeriesMachine::new)
                .langValue("三螺纳米锻造序列")
                .rotationState(RotationState.NON_Y_AXIS).allowExtendedFacing(false)
                .appearanceBlock(() -> MachineRegistrationSupport.requiredBlockBlock("gtlcore:naquadah_alloy_casing"))
                .recipeTypes(GTLRecipeTypes.NANO_FORGE_RECIPES)
                .recipeModifiers(NanoForgeSeriesMachine::recipe)
                .pattern(NanoForgeSeriesPattern::full)
                .tooltipBuilder(MachineTooltips.create(id,GTLRecipeTypes.NANO_FORGE_RECIPES))
                .workableCasingRenderer(new ResourceLocation("gtlcore","block/casings/hyper_mechanical_casing"),
                        GTCEu.id("block/multiblock/gcym/large_assembler"))
                .register();
    }
}


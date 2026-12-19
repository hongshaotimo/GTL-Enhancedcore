package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gtl.enhancedcore.common.integration.LegacyRecipeInputs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.ItemLike;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

/** Keep the supported inputs and accepted costs of the four affected Core machine recipes. */
@Mixin(targets = "org.gtlcore.gtlcore.data.recipe.MachineRecipe", remap = false)
public abstract class MachineRecipeInputTypesMixin {
    @ModifyArg(method = "init", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;inputItems(Ljava/lang/Object;)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"),
            slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=kubejs:essence_block"),
                    to = @At(value = "FIELD", target =
                            "Lorg/gtlcore/gtlcore/common/data/GTLMachines;BLOCK_BUS:Lcom/gregtechceu/gtceu/api/machine/MachineDefinition;")),
            index = 0, require = 1, allow = 1)
    private static Object enhancedcore$essenceBlockItem(Object block) {
        return ((ItemLike) block).asItem();
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;inputItems(Ljava/lang/Object;I)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"),
            slice = @Slice(from = @At(value = "FIELD", target =
                    "Lappeng/core/definitions/AEItems;SPEED_CARD:Lappeng/core/definitions/ItemDefinition;"),
                    to = @At(value = "FIELD", target =
                            "Lorg/gtlcore/gtlcore/common/data/machines/AdvancedMultiBlockMachineA;BLOCK_CONVERSION_ROOM:Lcom/gregtechceu/gtceu/api/machine/MultiblockMachineDefinition;")),
            index = 0, require = 1, allow = 1)
    private static Object enhancedcore$speedCardItem(Object definition) {
        return ((ItemLike) definition).asItem();
    }

    // The bare material has no form. It has never supplied an ingredient on GTCEu 1.4.4.
    // Do not silently invent an ingot, plate or casing requirement.
    @WrapOperation(method = "init", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;inputItems(Ljava/lang/Object;I)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"),
            slice = @Slice(from = @At(value = "FIELD", target =
                    "Lcom/gregtechceu/gtceu/common/data/GTMaterials;WatertightSteel:Lcom/gregtechceu/gtceu/api/data/chemical/material/Material;"),
                    to = @At(value = "FIELD", target =
                            "Lorg/gtlcore/gtlcore/common/data/machines/MultiBlockMachineB;WOOD_DISTILLATION:Lcom/gregtechceu/gtceu/api/machine/MultiblockMachineDefinition;")),
            require = 0, allow = 1)
    private static GTRecipeBuilder enhancedcore$woodInput(GTRecipeBuilder builder, Object input, int count,
                                                         Operation<GTRecipeBuilder> original) {
        if (LegacyRecipeInputs.GTCEU_144 && LegacyRecipeInputs.CORE_1234 && count == 16
                && input == GTMaterials.WatertightSteel && "gtceu:wood_distillation".equals(builder.id.toString())) {
            return builder;
        }
        return original.call(builder, input, count);
    }

    // The whole tier array is not an ingredient. Picking its only populated index would add a MAX gate.
    @WrapOperation(method = "init", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;inputItems(Ljava/lang/Object;I)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"),
            slice = @Slice(from = @At(value = "FIELD", target =
                    "Lorg/gtlcore/gtlcore/common/data/GTLMachines;NEUTRON_COMPRESSOR:[Lcom/gregtechceu/gtceu/api/machine/MachineDefinition;"),
                    to = @At(value = "FIELD", target =
                            "Lorg/gtlcore/gtlcore/common/data/machines/AdditionalMultiBlockMachine;ADVANCED_NEUTRON_ACTIVATOR:Lcom/gregtechceu/gtceu/api/machine/MultiblockMachineDefinition;")),
            require = 0, allow = 1)
    private static GTRecipeBuilder enhancedcore$neutronInput(GTRecipeBuilder builder, Object input, int count,
                                                            Operation<GTRecipeBuilder> original) {
        if (LegacyRecipeInputs.GTCEU_144 && LegacyRecipeInputs.CORE_1234 && count == 16
                && input == GTLMachines.NEUTRON_COMPRESSOR && "gtceu:advanced_neutron_activator".equals(builder.id.toString())) {
            return builder;
        }
        return original.call(builder, input, count);
    }
}

package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtladd.gtladditions.common.machine.multiblock.controller.mutable.MutableSuprachronalAssemblyLineMachine;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** An optical receiver cannot veto a recipe that carries no research requirement. */
@Mixin(value = MutableSuprachronalAssemblyLineMachine.class, remap = false)
public abstract class SuprachronalDataCheckMixin {
    @WrapOperation(method = "DATA_CHECK$lambda$1", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/capability/IDataAccessHatch;isRecipeAvailable(Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Z"), require = 1)
    private static boolean enhanced$checkResearch(IDataAccessHatch hatch, GTRecipe recipe, Operation<Boolean> original) {
        return (MachineOverrideConfig.current().enhanceOriginalMachines()
                && recipe.conditions.stream().noneMatch(ResearchCondition.class::isInstance))
                || original.call(hatch, recipe);
    }
}

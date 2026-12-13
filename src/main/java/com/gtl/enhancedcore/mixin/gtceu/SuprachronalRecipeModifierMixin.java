package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.SuprachronalAssemblyLineMachine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WorkableMultiblockMachine.class, remap = false, priority = 1200)
public abstract class SuprachronalRecipeModifierMixin {
    // Target the data-hatch call in GTLCore's doModifyRecipe overwrite, not the other part modifiers.
    @WrapOperation(method = "doModifyRecipe", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/capability/IDataAccessHatch;modifyRecipe(Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;"), require = 1)
    private GTRecipe enhanced$allowRecipeWithoutResearch(IDataAccessHatch hatch, GTRecipe recipe, Operation<GTRecipe> original) {
        if ((Object)this instanceof SuprachronalAssemblyLineMachine && MachineOverrideConfig.current().enhanceOriginalMachines()
                && recipe.conditions.stream().noneMatch(ResearchCondition.class::isInstance)) return recipe;
        return original.call(hatch, recipe);
    }
}

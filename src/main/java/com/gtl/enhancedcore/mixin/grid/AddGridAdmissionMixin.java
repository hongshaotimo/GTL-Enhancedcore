package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.grid.GridGuard;
import com.gtladd.gtladditions.utils.recipe.RecipeCalculationHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ADD final batch, before either the chance roll or InputMatch.consume. */
@Mixin(value = RecipeCalculationHelper.class, remap = false)
public abstract class AddGridAdmissionMixin {
    @Inject(method = "prepareAndConsumeRecipe", at = @At("HEAD"), cancellable = true)
    private void enhanced$admission(IRecipeLogicMachine machine, GTRecipe recipe, CallbackInfoReturnable<GTRecipe> cir) {
        if (!GridGuard.recipe(machine.self(), recipe)) cir.setReturnValue(null);
    }
}

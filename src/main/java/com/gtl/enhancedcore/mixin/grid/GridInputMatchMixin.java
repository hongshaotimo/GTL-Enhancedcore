package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.grid.GridGuard;
import org.gtlcore.gtlcore.api.recipe.RecipeRunner;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RecipeRunner.InputMatch.class, remap = false)
public abstract class GridInputMatchMixin {
    @Shadow @Final private IRecipeLogicMachine holder;
    @Inject(method = "consume", at = @At("HEAD"), cancellable = true)
    private void enhanced$beforeTake(GTRecipe recipe, CallbackInfoReturnable<Boolean> cir) {
        if (!GridGuard.recipe(holder.self(), recipe)) cir.setReturnValue(false);
    }
}

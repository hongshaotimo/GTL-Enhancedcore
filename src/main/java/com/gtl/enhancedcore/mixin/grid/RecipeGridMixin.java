package com.gtl.enhancedcore.mixin.grid;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.grid.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve paid progress during the native WAITING state. Never toggle workingEnabled. */
@Mixin(value = RecipeLogic.class, remap = false, priority = 1150)
public abstract class RecipeGridMixin {
    // Use GT's normal failed-admission branch. A bare return here would leave the just-finished
    // recipe at progress == duration if the next batch was denied by a newly reached floor.
    @WrapOperation(method = "setupRecipe", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/machine/feature/IRecipeLogicMachine;beforeWorking(Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)Z"),
            require = 1, allow = 1)
    private boolean enhanced$admission(IRecipeLogicMachine host, GTRecipe recipe, Operation<Boolean> original) {
        return GridGuard.recipe(host.self(), recipe) && original.call(host, recipe);
    }

    @Inject(method = "doDamping", at = @At("HEAD"), cancellable = true)
    private void enhanced$keepProgress(CallbackInfo ci) {
        if (GridInsights.reserveBlocked(((RecipeLogic)(Object)this).getMachine())) ci.cancel();
    }
}

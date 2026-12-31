package com.gtl.enhancedcore.mixin.parallelcheck;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.parallelcheck.OrdinaryParallel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RecipeLogic.class, remap = false, priority = 720)
public abstract class OrdinaryStartMixin {
    @Inject(method = "setupRecipe", at = @At("RETURN"))
    private void parallelCheck$started(GTRecipe recipe, CallbackInfo ci) {
        OrdinaryParallel.started((RecipeLogic) (Object) this, recipe);
    }
}

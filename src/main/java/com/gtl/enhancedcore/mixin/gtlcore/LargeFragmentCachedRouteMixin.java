package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GTLCore checks the cached recipe again at the next batch boundary. */
@Mixin(value = RecipeRunnerHelper.class, remap = false)
public abstract class LargeFragmentCachedRouteMixin {
    @Inject(method = "matchRecipe", at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$preferDrilling(IRecipeCapabilityHolder holder, GTRecipe recipe,
                                                    CallbackInfoReturnable<Boolean> cir) {
        if (WorldFragmentRecipes.yieldLargePlain(holder, recipe)) cir.setReturnValue(false);
    }
}

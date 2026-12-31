package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.GTRecipeLookup;
import com.gregtechceu.gtceu.api.recipe.lookup.RecipeIterator;
import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.gtlcore.gtlcore.api.recipe.IAdditionalRecipeIterator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A native lookup entry cannot be both a recipe leaf and the start of a longer input route. */
@Mixin(value = GTRecipeLookup.class, priority = 1100, remap = false)
public abstract class WorldFragmentLookupMixin {
    @Shadow @Final private GTRecipeType recipeType;

    @WrapOperation(method = "getRecipeIterator", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/mixin/gtm/api/recipe/RecipeIteratorAccessor;newRecipeIterator(Lcom/gregtechceu/gtceu/api/recipe/GTRecipeType;Ljava/util/List;Ljava/util/function/Predicate;)Lcom/gregtechceu/gtceu/api/recipe/lookup/RecipeIterator;"), require = 1)
    private RecipeIterator enhancedcore$skipConflictingFragmentIndex(GTRecipeType type,
            List<List<AbstractMapIngredient>> ingredients, Predicate<GTRecipe> predicate,
            Operation<RecipeIterator> original) {
        return original.call(type, WorldFragmentRecipes.isFragmentType(type) ? null : ingredients, predicate);
    }

    @Inject(method = "getRecipeIterator", at = @At("RETURN"), require = 1)
    private void enhancedcore$addFragmentRoutes(IRecipeCapabilityHolder holder, Predicate<GTRecipe> predicate,
            CallbackInfoReturnable<RecipeIterator> cir) {
        if (!WorldFragmentRecipes.isFragmentType(recipeType)) return;
        var matchingRoutes = WorldFragmentRecipes.routes(recipeType).stream()
                .filter(WorldFragmentRecipes.matching(holder)).toList();
        var iterator = (IAdditionalRecipeIterator) cir.getReturnValue();
        var patternRecipes = iterator.getAdditionalRecipes();
        if (patternRecipes == null) {
            iterator.setAdditionalRecipes(matchingRoutes);
        } else if (!matchingRoutes.isEmpty() || WorldFragmentRecipes.collector(holder)) {
            var recipes = new ArrayList<>(patternRecipes);
            for (var recipe : matchingRoutes) {
                if (patternRecipes.stream().noneMatch(pattern -> pattern.getId().equals(recipe.getId()))) recipes.add(recipe);
            }
            WorldFragmentRecipes.prioritizeDrills(holder, recipes);
            iterator.setAdditionalRecipes(recipes);
        }
    }

    @Inject(method = "find", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/recipe/lookup/GTRecipeLookup;prepareRecipeFind(Lcom/gregtechceu/gtceu/api/capability/recipe/IRecipeCapabilityHolder;)Ljava/util/List;"), cancellable = true, require = 1)
    private void enhancedcore$findFragmentRoute(IRecipeCapabilityHolder holder, Predicate<GTRecipe> predicate,
            CallbackInfoReturnable<GTRecipe> cir) {
        if (!WorldFragmentRecipes.isFragmentType(recipeType)) return;
        cir.setReturnValue(WorldFragmentRecipes.routes(recipeType).stream().filter(WorldFragmentRecipes.matching(holder).and(predicate))
                .findFirst().orElse(null));
    }
}

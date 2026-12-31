package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.Branch;
import com.gregtechceu.gtceu.api.recipe.lookup.RecipeIterator;
import com.gtl.enhancedcore.common.performance.RecipeTreeSearch;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = RecipeIterator.class, priority = 1100, remap = false)
public abstract class RecipeTreeCollectMixin {
    @Dynamic("GTLCore RecipeIteratorMixin supplies the complete search used by both addons")
    @Redirect(method = "gtlCore$findNextRecipeSet()Z", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/api/recipe/IRecipeIterator;diveIngredientTreeFindRecipeCollection("
                    + "Ljava/util/List;Lcom/gregtechceu/gtceu/api/recipe/lookup/Branch;Ljava/util/function/Predicate;"
                    + "Ljava/util/Set;)Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;"), require = 1, allow = 1)
    private GTRecipe enhancedcore$collect(List<AbstractMapIngredient> keys, Branch tree,
            Predicate<GTRecipe> accepts, Set<GTRecipe> recipes) {
        return RecipeTreeSearch.collect(keys, tree, accepts, recipes);
    }
}

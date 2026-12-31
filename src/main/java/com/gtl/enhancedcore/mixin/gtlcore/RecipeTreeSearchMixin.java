package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.Branch;
import com.gregtechceu.gtceu.api.recipe.lookup.GTRecipeLookup;
import com.gtl.enhancedcore.common.performance.RecipeTreeSearch;
import java.util.List;
import java.util.function.Predicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Target Core's merged multiblock branch only. Primitive and single-block lookups stay native. */
@Mixin(value = GTRecipeLookup.class, priority = 1100, remap = false)
public abstract class RecipeTreeSearchMixin {
    @Redirect(method = "recurseIngredientTreeFindRecipe(Ljava/util/List;Lcom/gregtechceu/gtceu/api/recipe/lookup/Branch;"
            + "Ljava/util/function/Predicate;IIJ)Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;",
            at = @At(value = "INVOKE", target = "Lorg/gtlcore/gtlcore/api/recipe/IRecipeIterator;"
                    + "diveIngredientTreeFindRecipe(Ljava/util/List;Lcom/gregtechceu/gtceu/api/recipe/lookup/Branch;"
                    + "Ljava/util/function/Predicate;)Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;"),
            require = 1, allow = 1)
    private GTRecipe enhancedcore$first(List<AbstractMapIngredient> keys, Branch tree, Predicate<GTRecipe> accepts) {
        return RecipeTreeSearch.first(keys, tree, accepts);
    }
}

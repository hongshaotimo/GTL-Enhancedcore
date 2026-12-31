package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.Branch;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.List;
import java.util.RandomAccess;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import org.gtlcore.gtlcore.api.recipe.IRecipeIterator;

/** Single and complete searches traverse the same tree. No recipe or successful match survives the call. */
public final class RecipeTreeSearch {
    private RecipeTreeSearch() {}

    /**
     * Core uses a HashMap per visited branch and per ingredient kind. With distinct hashes every
     * ingredient is its own lookup. Keep Core's exact cache semantics for collisions, especially
     * GT's asymmetric NBT matching keys. No sorting or deduplication of the caller's inputs.
     */
    public static boolean direct(List<AbstractMapIngredient> keys) {
        if (!(keys instanceof RandomAccess)) return false;
        int count = keys.size();
        if (count > 16) {
            var hashes = new IntOpenHashSet(count);
            for (int i = 0; i < count; i++) if (!hashes.add(keys.get(i).hashCode())) return false;
            return true;
        }
        long seen = 0;
        for (int i = 0; i < count; i++) {
            int hash = keys.get(i).hashCode();
            long bit = 1L << (hash ^ hash >>> 16);
            if ((seen & bit) != 0) {
                for (int j = 0; j < i; j++) if (hash == keys.get(j).hashCode()) return false;
            }
            seen |= bit;
        }
        return true;
    }

    public static GTRecipe first(List<AbstractMapIngredient> keys, Branch branch, Predicate<GTRecipe> accepts) {
        return direct(keys) ? search(keys, branch, accepts, null)
                : IRecipeIterator.diveIngredientTreeFindRecipe(keys, branch, accepts);
    }

    public static GTRecipe collect(List<AbstractMapIngredient> keys, Branch branch,
                                   Predicate<GTRecipe> accepts, Set<GTRecipe> recipes) {
        return direct(keys) ? search(keys, branch, accepts, recipes)
                : IRecipeIterator.diveIngredientTreeFindRecipeCollection(keys, branch, accepts, recipes);
    }

    /** A null destination selects first-match mode. Complete mode always returns null, as in Core. */
    private static GTRecipe search(List<AbstractMapIngredient> keys, Branch branch,
                                  Predicate<GTRecipe> accepts, Set<GTRecipe> destination) {
        for (int i = 0; i < keys.size(); i++) {
            var key = keys.get(i);
            var edge = IRecipeIterator.determineRootNodes(key, branch).get(key);
            if (edge == null) continue;
            Object node = edge.map(Function.identity(), Function.identity());
            if (node instanceof GTRecipe recipe) {
                if (!accepts.test(recipe)) continue;
                if (destination == null) return recipe;
                destination.add(recipe);
            } else {
                var found = search(keys, (Branch) node, accepts, destination);
                if (found != null) return found;
            }
        }
        return null;
    }
}

package com.gtl.enhancedcore.common.recipe.iv;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.crafting.Ingredient;
import org.gtlcore.gtlcore.api.recipe.IGTRecipe;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;

/** The committed recipe is callback context; only its extra tick IO reaches native payment. */
public final class IvNativeRecipeContext {
    private IvNativeRecipeContext() {}

    public static GTRecipe tickRecipe(GTRecipe committed) {
        GTRecipe tick;
        if (committed.getClass() == GTRecipe.class && materialOnly(committed.inputs) && materialOnly(committed.outputs)) {
            // GTCEu 1.4.4 copy(), except the two already-settled maps formerly copied then cleared.
            // Keep the native constructor (including its Mixin hooks) and all tick IO, even EU,
            // until after construction. As in copy(), conditions and data keep their native identity.
            tick = new GTRecipe(committed.recipeType, committed.id, new HashMap<>(), new HashMap<>(),
                    committed.copyContents(committed.tickInputs, null), committed.copyContents(committed.tickOutputs, null),
                    new HashMap<>(committed.inputChanceLogics), new HashMap<>(committed.outputChanceLogics),
                    new HashMap<>(committed.tickInputChanceLogics), new HashMap<>(committed.tickOutputChanceLogics),
                    new ArrayList<>(committed.conditions), new ArrayList<>(committed.ingredientActions),
                    committed.data, committed.duration, committed.isFuel);
        } else {
            tick = committed.copy();
            tick.inputs.clear();
            tick.outputs.clear();
        }
        tick.tickInputs.remove(EURecipeCapability.CAP);
        IGTRecipe.of(tick).setHasTick(!tick.tickInputs.isEmpty() || !tick.tickOutputs.isEmpty());
        return tick;
    }

    /** Preserve custom capability, Content and ingredient copy callbacks, including random providers. */
    private static boolean materialOnly(Map<RecipeCapability<?>, List<Content>> contents) {
        for (var entry : contents.entrySet()) {
            boolean item = entry.getKey() == ItemRecipeCapability.CAP;
            if (!item && entry.getKey() != FluidRecipeCapability.CAP) return false;
            if (entry.getValue() == null) return false;
            for (var value : entry.getValue()) {
                if (value == null || value.getClass() != Content.class || value.content == null) return false;
                Object ingredient = value.content;
                if (item) {
                    if (ingredient.getClass() == SizedIngredient.class || ingredient.getClass() == LongIngredient.class)
                        ingredient = ((SizedIngredient) ingredient).getInner();
                    if (ingredient == null || ingredient.getClass() != Ingredient.class) return false;
                } else {
                    if (ingredient.getClass() != FluidIngredient.class) return false;
                    for (var fluid : ((FluidIngredient) ingredient).values)
                        if (fluid == null || fluid.getClass() != FluidIngredient.FluidValue.class &&
                                fluid.getClass() != FluidIngredient.TagValue.class) return false;
                }
            }
        }
        return true;
    }
}

package com.gtl.enhancedcore.client.gui;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;

/** A registered recipe is an identity, not a permanent recipe screen. */
public final class GtRecipeUiOwnership {
    private GtRecipeUiOwnership() {}

    public static <R> R materialize(R recipe) {
        if (recipe instanceof GTRecipeWrapper wrapper && wrapper.getWidget() instanceof IndexRoot) {
            // The replacement has exactly the same runtime class and GT recipe.
            @SuppressWarnings("unchecked") R view = (R) new GTRecipeWrapper(wrapper.recipe);
            return view;
        }
        return recipe;
    }

    /** Core's fast metadata reader stops at the template size, even when a recipe has additional pages. */
    public static void indexOverflow(IRecipeLayoutBuilder builder, GTRecipe recipe) {
        var type = recipe.recipeType;
        var item = ItemRecipeCapability.CAP;
        var fluid = FluidRecipeCapability.CAP;
        indexTail(builder, RecipeIngredientRole.INPUT, recipe.getInputContents(item), type.getMaxInputs(item),
                recipe.getInputContents(fluid), type.getMaxInputs(fluid));
        indexTail(builder, RecipeIngredientRole.OUTPUT, recipe.getOutputContents(item), type.getMaxOutputs(item),
                recipe.getOutputContents(fluid), type.getMaxOutputs(fluid));
    }

    private static void indexTail(IRecipeLayoutBuilder builder, RecipeIngredientRole role, List<Content> items,
                                  int itemSlots, List<Content> fluids, int fluidSlots) {
        if (items.size() <= itemSlots && fluids.size() <= fluidSlots) return;
        var extra = builder.addInvisibleIngredients(role);
        for (int i = Math.max(0, itemSlots); i < items.size(); i++) {
            var ingredient = ItemRecipeCapability.CAP.of(items.get(i).content);
            if (!ingredient.isEmpty()) extra.addIngredients(ingredient);
        }
        for (int i = Math.max(0, fluidSlots); i < fluids.size(); i++) {
            for (var stack : FluidRecipeCapability.CAP.of(fluids.get(i).content).getStacks()) {
                if (!stack.isEmpty()) extra.addFluidStack(stack.getFluid(), stack.getAmount(), stack.getTag());
            }
        }
    }

    /** Constructed only by the injected GTRecipeWrapper index factory. */
    public static final class IndexRoot extends Widget {
        public IndexRoot() {
            super(0, 0, 0, 0);
        }
    }

    public interface Layout {
        void enhancedcore$setIndexedRecipe(Object recipe);

        Object enhancedcore$getDisplayRecipe();
    }
}

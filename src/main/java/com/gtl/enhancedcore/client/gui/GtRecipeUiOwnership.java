package com.gtl.enhancedcore.client.gui;

import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.lowdragmc.lowdraglib.gui.widget.Widget;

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

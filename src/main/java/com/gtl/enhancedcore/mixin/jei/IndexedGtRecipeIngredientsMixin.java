package com.gtl.enhancedcore.mixin.jei;

import com.gtl.enhancedcore.client.gui.GtRecipeUiOwnership;
import com.lowdragmc.lowdraglib.jei.ModularUIRecipeCategory;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = ModularUIRecipeCategory.class, remap = false)
public abstract class IndexedGtRecipeIngredientsMixin {
    @ModifyVariable(method = "setRecipe(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;"
            + "Lcom/lowdragmc/lowdraglib/jei/ModularWrapper;Lmezz/jei/api/recipe/IFocusGroup;)V",
            at = @At("HEAD"), argsOnly = true, require = 1, allow = 1)
    private ModularWrapper<?> enhancedcore$readNativeIngredients(ModularWrapper<?> recipe) {
        // JEI's ingredient-only builder does not retain the renderers or their widgets.
        return GtRecipeUiOwnership.materialize(recipe);
    }
}

package com.gtl.enhancedcore.mixin.jei;

import com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeWrapper;
import com.gtl.enhancedcore.client.gui.GtRecipeUiOwnership;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.lowdragmc.lowdraglib.jei.ModularUIRecipeCategory;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.library.gui.recipes.supplier.builder.IngredientSupplierBuilder;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ModularUIRecipeCategory.class, remap = false)
public abstract class IndexedGtRecipeIngredientsMixin {
    @WrapMethod(method = "setRecipe(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;"
            + "Lcom/lowdragmc/lowdraglib/jei/ModularWrapper;Lmezz/jei/api/recipe/IFocusGroup;)V", require = 1, allow = 1)
    private void enhancedcore$readNativeIngredients(IRecipeLayoutBuilder builder, ModularWrapper<?> recipe,
                                                     IFocusGroup focuses, Operation<Void> original) {
        // GTLCore indexes deferred widgets at HEAD. It must see the native widget, not our empty index root.
        original.call(builder, GtRecipeUiOwnership.materialize(recipe), focuses);
        if (builder instanceof IngredientSupplierBuilder && recipe instanceof GTRecipeWrapper gt) {
            GtRecipeUiOwnership.indexOverflow(builder, gt.recipe);
        }
    }
}

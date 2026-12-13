package com.gtl.enhancedcore.mixin.jei;

import com.gtl.enhancedcore.client.gui.GtRecipeUiOwnership;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Collection;
import java.util.Optional;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.drawable.IScalableDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.category.extensions.IRecipeCategoryDecorator;
import mezz.jei.api.runtime.IIngredientManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "mezz.jei.library.gui.recipes.RecipeLayout", remap = false)
public abstract class GtRecipeLayoutOwnershipMixin<R> implements GtRecipeUiOwnership.Layout {
    @Shadow @Final private R recipe;
    @Unique private Object enhancedcore$indexedRecipe;

    @WrapMethod(method = "create", require = 1)
    private static <T> Optional<IRecipeLayoutDrawable<T>> enhancedcore$ownDisplayUi(
            IRecipeCategory<T> category, Collection<IRecipeCategoryDecorator<T>> decorators, T recipe,
            IFocusGroup focuses, IIngredientManager ingredients, IScalableDrawable background, int padding,
            Operation<Optional<IRecipeLayoutDrawable<T>>> original) {
        T view = GtRecipeUiOwnership.materialize(recipe);
        var layout = original.call(category, decorators, view, focuses, ingredients, background, padding);
        if (view != recipe && layout.isPresent()) {
            ((GtRecipeUiOwnership.Layout) layout.get()).enhancedcore$setIndexedRecipe(recipe);
        }
        return layout;
    }

    @Inject(method = "getRecipe", at = @At("HEAD"), cancellable = true, require = 1)
    private void enhancedcore$preserveBookmarkAndTransferIdentity(CallbackInfoReturnable<Object> callback) {
        if (enhancedcore$indexedRecipe != null) callback.setReturnValue(enhancedcore$indexedRecipe);
    }

    @Override
    public void enhancedcore$setIndexedRecipe(Object recipe) {
        enhancedcore$indexedRecipe = recipe;
    }

    @Override
    public Object enhancedcore$getDisplayRecipe() {
        return recipe;
    }
}

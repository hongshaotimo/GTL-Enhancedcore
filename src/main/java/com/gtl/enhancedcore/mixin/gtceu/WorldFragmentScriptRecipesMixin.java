package com.gtl.enhancedcore.mixin.gtceu;

import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.gregtechceu.gtceu.integration.kjs.GregTechKubeJSPlugin", remap = false)
public abstract class WorldFragmentScriptRecipesMixin {
    @Inject(method = "injectRuntimeRecipes", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target =
            "Ldev/latvian/mods/kubejs/recipe/RecipesEventJS;runInParallel(Ljava/lang/Runnable;)V"), require = 1)
    private void enhancedcore$mergeWorldFragments(@Coerce Object event, RecipeManager manager,
            Map<ResourceLocation, Recipe<?>> recipes, CallbackInfo ci) {
        com.gtl.enhancedcore.common.recipe.CircuitRecipeMerge.apply(recipes);
        WorldFragmentRecipes.merge(recipes);
    }
}

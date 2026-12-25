package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gtl.enhancedcore.common.recipe.GridEnergyHatchRecipes;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import java.util.Map;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.gregtechceu.gtceu.integration.kjs.GregTechKubeJSPlugin", remap = false)
public abstract class GridEnergyHatchGeneratedRecipesMixin {
    // GTCEu builds KJS machine recipes, generated research and disassembly again before filling GT lookups.
    @Inject(method = "lambda$injectRuntimeRecipes$40", at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$gridGeneratedRecipes(Map<ResourceLocation, Recipe<?>> recipes,
            FinishedRecipe finished, CallbackInfo ci) {
        var id = finished.getId();
        var source = finished.serializeRecipe();
        if (com.gtl.enhancedcore.common.recipe.FusionCoreRecipes.obsolete(source)) { ci.cancel(); return; }
        if (!GridEnergyHatches.enabled()) return; // serializer handles remaining live fusion inputs
        var rewritten = GridEnergyHatchRecipes.rewrite(id, source);
        if (rewritten != null) {
            GTRecipe recipe = GTRecipeSerializer.SERIALIZER.fromJson(id, rewritten);
            recipes.put(id, recipe);
        }
        ci.cancel();
    }
}

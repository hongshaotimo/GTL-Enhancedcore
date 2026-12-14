package com.gtl.enhancedcore.mixin.mc;

import com.google.gson.JsonElement;
import com.gtl.enhancedcore.common.recipe.GridEnergyHatchRecipes;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = RecipeManager.class, priority = 100)
public abstract class GridEnergyHatchPackRecipesMixin {
    @ModifyVariable(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), argsOnly = true, require = 1)
    private Map<ResourceLocation, JsonElement> enhancedcore$gridPackRecipes(Map<ResourceLocation, JsonElement> recipes) {
        return GridEnergyHatchRecipes.rewritePack(recipes);
    }
}

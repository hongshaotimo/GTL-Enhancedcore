package com.gtl.enhancedcore.mixin.gtlcore;

import com.google.gson.JsonObject;
import com.gtl.enhancedcore.common.recipe.C2RecipeDelta;
import com.gtl.enhancedcore.common.recipe.GridEnergyHatchRecipes;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "org.gtlcore.gtlcore.integration.kjs.recipes.C2Recipes", remap = false)
public abstract class C2CraftingDeltaMixin {
    @Inject(method = "crafting", at = @At("HEAD"), cancellable = true, require = 1)
    private static void enhancedcore$craft(Map<ResourceLocation, Recipe<?>> recipes, String key,
            JsonObject raw, CallbackInfo ci) {
        var json = C2RecipeDelta.crafting(key, raw);
        if (json == raw) return;
        if (json != null) {
            var id = new ResourceLocation(key);
            recipes.put(id, GridEnergyHatchRecipes.read(id, json));
        }
        ci.cancel();
    }
}

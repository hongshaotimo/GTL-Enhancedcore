
package com.gtl.enhancedcore.mixin.gtceu;

import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gtl.enhancedcore.common.recipe.FusionCoreRecipes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Covers native GT load entry points outside the merged data map as well; a rewritten recipe is a no-op. */
@Mixin(value = GTRecipeSerializer.class, remap = false)
public abstract class FusionRecipeSerializerMixin {
    @ModifyVariable(method = "fromJson(Lnet/minecraft/resources/ResourceLocation;Lcom/google/gson/JsonObject;)"
            + "Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;", at = @At("HEAD"), argsOnly = true, index = 2, require = 1)
    private JsonObject enhanced$gateFusionInputs(JsonObject json) {
        return FusionCoreRecipes.rewriteOne(json);
    }
}

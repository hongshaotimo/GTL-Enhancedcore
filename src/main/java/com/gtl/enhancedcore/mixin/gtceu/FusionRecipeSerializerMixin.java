
package com.gtl.enhancedcore.mixin.gtceu;

import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gtl.enhancedcore.common.recipe.FusionCoreRecipes;
import com.gtl.enhancedcore.common.recipe.FusionConsumerBills;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Covers native GT load entry points outside the merged data map as well; a rewritten recipe is a no-op. */
@Mixin(value = GTRecipeSerializer.class, remap = false)
public abstract class FusionRecipeSerializerMixin {
    // Expand actual consuming slots after normal decoding (never rewrite research or item registration).
    @Inject(method = "fromJson(Lnet/minecraft/resources/ResourceLocation;Lcom/google/gson/JsonObject;)"
            + "Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;", at = @At("RETURN"), require = 1)
    private void enhanced$expandTierInputs(ResourceLocation id, JsonObject json, CallbackInfoReturnable<GTRecipe> cir) {
        FusionConsumerBills.expand(id, cir.getReturnValue());
    }

    @ModifyVariable(method = "fromJson(Lnet/minecraft/resources/ResourceLocation;Lcom/google/gson/JsonObject;)"
            + "Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;", at = @At("HEAD"), argsOnly = true, index = 2, require = 1)
    private JsonObject enhanced$gateFusionInputs(JsonObject json) {
        return FusionCoreRecipes.rewriteOne(json);
    }
}

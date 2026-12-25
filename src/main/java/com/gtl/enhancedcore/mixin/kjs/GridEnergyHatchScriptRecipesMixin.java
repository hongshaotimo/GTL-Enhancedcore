package com.gtl.enhancedcore.mixin.kjs;

import com.google.gson.JsonObject;
import com.gtl.enhancedcore.common.recipe.GridEnergyHatchRecipes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.recipe.RecipeJS", remap = false)
public abstract class GridEnergyHatchScriptRecipesMixin {
    @Shadow public JsonObject json;
    @Shadow public abstract ResourceLocation getOrCreateId();

    // The first path parses new/modified definitions; the other reuses an original cached recipe.
    @Inject(method = "createRecipe", at = {
            @At(value = "INVOKE", target = "Ldev/latvian/mods/kubejs/platform/RecipePlatformHelper;fromJson(Lnet/minecraft/world/item/crafting/RecipeSerializer;Lnet/minecraft/resources/ResourceLocation;Lcom/google/gson/JsonObject;)Lnet/minecraft/world/item/crafting/Recipe;"),
            @At(value = "INVOKE", target = "Lorg/apache/commons/lang3/mutable/MutableObject;getValue()Ljava/lang/Object;")
    }, cancellable = true, require = 2)
    private void enhancedcore$gridHatches(CallbackInfoReturnable<Recipe<?>> cir) {
        var id = getOrCreateId();
        if (com.gtl.enhancedcore.common.recipe.FusionCoreRecipes.obsolete(json)) { cir.setReturnValue(null); return; }
        var fused = com.gtl.enhancedcore.common.recipe.FusionCoreRecipes.rewriteOne(json);
        var rewritten = GridEnergyHatchRecipes.rewrite(id, fused);
        if (rewritten != json) cir.setReturnValue(rewritten == null ? null : GridEnergyHatchRecipes.read(id, rewritten));
    }
}

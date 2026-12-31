package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gtl.enhancedcore.common.recipe.Dt3RecipeTypes;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = GTRecipe.class, remap = false)
public abstract class Dt3RecipeRoutingMixin {
    // Both constructors reach this overload. Route its argument before the final field is set,
    // preserving the original ID, conditions, slot names, capabilities and network codec.
    @ModifyVariable(method = "<init>(Lcom/gregtechceu/gtceu/api/recipe/GTRecipeType;Lnet/minecraft/resources/ResourceLocation;"
            + "Ljava/util/Map;Ljava/util/Map;Ljava/util/Map;Ljava/util/Map;Ljava/util/Map;Ljava/util/Map;"
            + "Ljava/util/Map;Ljava/util/Map;Ljava/util/List;Ljava/util/List;Lnet/minecraft/nbt/CompoundTag;IZ)V",
            at = @At("HEAD"), argsOnly = true, require = 1, allow = 1)
    private static GTRecipeType dt3$route(GTRecipeType type, @Local(argsOnly = true) CompoundTag data) {
        return Dt3RecipeTypes.route(type, data);
    }
}

package com.gtl.enhancedcore.mixin.mc;

import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gtl.enhancedcore.common.recipe.WorldFragmentRecipes;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs before the GT lookup is rebuilt when vanilla, rather than KubeJS, loads the recipes. */
@Mixin(value = RecipeManager.class, priority = 1100)
public abstract class WorldFragmentRecipesMixin {
    @Shadow private Map<RecipeType<?>, Map<ResourceLocation, Recipe<?>>> recipes;
    @Shadow private Map<ResourceLocation, Recipe<?>> byName;

    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("TAIL"), require = 1)
    private void enhancedcore$mergeWorldFragments(CallbackInfo ci) {
        Map<ResourceLocation, Recipe<?>> merged = new HashMap<>();
        var byType = new HashMap<>(recipes);
        var byId = new HashMap<>(byName);
        for (var entry : recipes.entrySet()) {
            if (!(entry.getKey() instanceof GTRecipeType type) || !WorldFragmentRecipes.isFragmentType(type)) continue;
            byType.remove(type);
            merged.putAll(entry.getValue());
            byId.keySet().removeAll(entry.getValue().keySet());
        }
        WorldFragmentRecipes.merge(merged);
        Map<RecipeType<?>, Map<ResourceLocation, Recipe<?>>> fragmentTypes = new HashMap<>();
        merged.forEach((id, recipe) -> fragmentTypes.computeIfAbsent(recipe.getType(), ignored -> new HashMap<>()).put(id, recipe));
        fragmentTypes.forEach((type, entries) -> byType.put(type, Map.copyOf(entries)));
        byId.putAll(merged);
        recipes = Map.copyOf(byType);
        byName = Map.copyOf(byId);
    }
}

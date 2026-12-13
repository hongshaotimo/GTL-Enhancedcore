package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.List;
import java.util.Map;
import org.gtlcore.gtlcore.api.machine.trait.MEIORecipeHandlePart;
import org.gtlcore.gtlcore.api.machine.trait.RecipeHandlePart;
import org.gtlcore.gtlcore.api.recipe.RecipeRunner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = RecipeRunner.class, remap = false)
public interface NativeBatchOutputAccessor {
    @Invoker("fillContent")
    static Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>> enhancedcore$outputContents(
            Map<RecipeCapability<?>, List<Content>> entries, GTRecipe recipe, IRecipeCapabilityHolder holder,
            Map<RecipeCapability<?>, Object2IntMap<?>> chances, boolean simulated) {
        throw new AssertionError();
    }

    @Invoker("handleMEOutput")
    static Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>> enhancedcore$deliverToMe(
            List<MEIORecipeHandlePart<?>> handlers, Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>> contents,
            boolean simulated) {
        throw new AssertionError();
    }

    @Invoker("handleNormalOutput")
    static Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>> enhancedcore$deliverToHatches(
            List<RecipeHandlePart> handlers, GTRecipe recipe,
            Reference2ObjectOpenHashMap<RecipeCapability<?>, List<Object>> contents, boolean simulated) {
        throw new AssertionError();
    }
}

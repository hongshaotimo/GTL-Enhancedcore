package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.recipe.lookup.GTRecipeLookup;
import com.gtl.enhancedcore.common.performance.PatternIngredients;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import it.unimi.dsi.fastutil.ints.Int2ReferenceArrayMap;
import org.gtlcore.gtlcore.api.capability.IMERecipeHandler;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Bypass only the three linear-search maps. Core still compresses, converts and sorts every slot. */
@Mixin(value = GTRecipeLookup.class, priority = 1100, remap = false)
public abstract class PatternIngredientLookupMixin {
    @Unique private static final IMERecipeHandler<?, ?>[] enhancedcore$noHandlers = new IMERecipeHandler<?, ?>[0];

    @Dynamic("GTLCore fix2 merges the ME holder lookup into GTRecipeLookup")
    @ModifyExpressionValue(method = "gtlCore$fromHolder", at = @At(value = "INVOKE", target =
            "Lorg/gtlcore/gtlcore/api/machine/trait/MEPatternRecipeHandlePart;getMERecipeHandlers()"
                    + "[Lorg/gtlcore/gtlcore/api/capability/IMERecipeHandler;"), require = 1, allow = 1)
    private IMERecipeHandler<?, ?>[] enhancedcore$groupPatternSlots(IMERecipeHandler<?, ?>[] handlers,
            @Local LocalRef<Int2ReferenceArrayMap<?>> finalMap) {
        var source = PatternIngredients.source(handlers);
        if (source == null || !finalMap.get().isEmpty()) return handlers;
        finalMap.set(source.enhancedcore$patternIngredients(finalMap.get()));
        return enhancedcore$noHandlers;
    }
}

package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.GTRecipeLookup;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/** Collapse only repeated virtual circuit keys within one search domain. Real handlers are untouched. */
@Mixin(value = GTRecipeLookup.class, priority = 1100, remap = false)
public abstract class CircuitSearchKeysMixin {
    @ModifyReturnValue(method = "prepareRecipeFind", at = @At("RETURN"), require = 1)
    private List<List<AbstractMapIngredient>> enhancedcore$uniqueCircuits(
            List<List<AbstractMapIngredient>> groups) {
        if (groups == null) return null;
        List<List<AbstractMapIngredient>> result = null;
        for (int index = 0; index < groups.size(); index++) {
            var keys = groups.get(index);
            if (keys.size() < 2) continue;
            // IntCircuitIngredient.circuitInput returns one singleton per setting (0..32).
            // GT's NBT map keys implement recipe matching, not general collection equality.
            IntCircuitIngredient first = null;
            IdentityHashMap<IntCircuitIngredient, Boolean> seen = null;
            List<AbstractMapIngredient> compact = null;
            for (int i = 0; i < keys.size(); i++) {
                var key = keys.get(i);
                if (key instanceof CircuitSearchKeyAccessor access
                        && access.enhancedcore$circuitIngredient() instanceof IntCircuitIngredient circuit) {
                    if (first == null) {
                        first = circuit;
                        continue;
                    }
                    if (seen == null) {
                        seen = new IdentityHashMap<>();
                        seen.put(first, Boolean.TRUE);
                    }
                    if (seen.put(circuit, Boolean.TRUE) != null) {
                        if (compact == null) compact = new ArrayList<>(keys.subList(0, i));
                        continue;
                    }
                }
                if (compact != null) compact.add(key);
            }
            if (compact != null) {
                if (result == null) result = new ArrayList<>(groups);
                result.set(index, compact);
            }
        }
        return result == null ? groups : result;
    }
}

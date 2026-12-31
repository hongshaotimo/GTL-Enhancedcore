package com.gtl.enhancedcore.mixin.parallelcheck;

import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gtl.enhancedcore.common.parallelcheck.OrdinaryParallel;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.mojang.datafixers.util.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe GTLCore's actual joint input result before tick capabilities. Optional on other implementations. */
// GTLCore overwrites both methods at 1000. Its overwrite must accept this observer,
// and the existing IV-only HEAD guards at 1200 must keep first refusal.
@Mixin(value = ParallelLogic.class, remap = false, priority = 1100)
public abstract class OrdinaryInputsMixin {
    @Inject(method = "getMaxRecipeMultiplier", require = 0, at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/api/recipe/IParallelLogic;getMaxParallel(Lcom/gregtechceu/gtceu/api/capability/recipe/IRecipeCapabilityHolder;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;J)J"))
    private static void parallelCheck$begin(GTRecipe recipe, IRecipeCapabilityHolder holder, int limit, CallbackInfoReturnable<Integer> cir) {
        OrdinaryParallel.beginInput(holder, limit);
    }

    @ModifyExpressionValue(method = "getMaxRecipeMultiplier", require = 0, at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/api/recipe/IParallelLogic;getMaxParallel(Lcom/gregtechceu/gtceu/api/capability/recipe/IRecipeCapabilityHolder;Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;J)J"))
    private static long parallelCheck$material(long result, GTRecipe recipe, IRecipeCapabilityHolder holder, int limit) {
        OrdinaryParallel.inputs(holder, recipe, limit, result);
        return result;
    }

    @ModifyReturnValue(method = "doParallelRecipes", at = @At("RETURN"), require = 0)
    private static Pair<GTRecipe,Integer> parallelCheck$copy(Pair<GTRecipe,Integer> result, GTRecipe input,
                                                            IRecipeLogicMachine machine, int limit, boolean changeDuration) {
        OrdinaryParallel.multiplied(input, machine, limit, changeDuration, result);
        return result;
    }
}

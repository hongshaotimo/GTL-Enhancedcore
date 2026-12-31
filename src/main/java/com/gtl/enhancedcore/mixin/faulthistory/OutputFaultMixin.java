package com.gtl.enhancedcore.mixin.faulthistory;

import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.faulthistory.FaultSignals;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only a real output operation, never the recipe search's speculative fit checks. */
@Mixin(value = RecipeRunnerHelper.class, remap = false, priority = 1100)
public abstract class OutputFaultMixin {
    @Inject(method = "handleRecipeOutput", at = @At("RETURN"))
    private static void fault$delivered(IRecipeLogicMachine machine, GTRecipe batch, CallbackInfoReturnable<Boolean> ci) {
        FaultSignals.output(machine, batch, ci.getReturnValueZ());
    }
}

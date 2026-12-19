package com.gtl.enhancedcore.mixin.gtladditions;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import com.gtladd.gtladditions.common.machine.multiblock.controller.BiologicalSimulationLaboratory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In ADD 3.6.9 the laboratory inherits both lifecycle methods from the shared logic. */
@Mixin(value = GTLAddMultipleRecipesLogic.class, remap = false, priority = 1200)
public abstract class IvNativeBiologicalInputGuardMixin {
    @Inject(method = {"findAndHandleRecipe", "onRecipeFinish"}, at = @At("HEAD"), cancellable = true, require = 2, allow = 2)
    private void iv$noSharedExecution(CallbackInfo ci) {
        if (((RecipeLogic) (Object) this).getMachine() instanceof BiologicalSimulationLaboratory lab
                && IvMachineScope.crossRecipeEnabled(lab)) ci.cancel();
    }
}

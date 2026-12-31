package com.gtl.enhancedcore.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gtl.enhancedcore.common.recipe.Dt3RecipeTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = MachineDefinition.class, remap = false)
public abstract class Dt3RecipeMountMixin {
    @ModifyVariable(method = "setRecipeTypes", at = @At("HEAD"), argsOnly = true, require = 1)
    private GTRecipeType[] dt3$mount(GTRecipeType[] types) {
        return Dt3RecipeTypes.mount(types);
    }
}

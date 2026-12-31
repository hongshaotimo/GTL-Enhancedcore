package com.gtl.enhancedcore.mixin.production;

import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.production.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value=RecipeRunnerHelper.class,remap=false)
public abstract class OutputMeterMixin {
    @WrapMethod(method="handleRecipeOutput")
    private static boolean production$output(IRecipeLogicMachine m,GTRecipe r,Operation<Boolean> original){
        if (!ProductionMeter.watching(m) && !com.gtl.enhancedcore.common.materialtrace.MaterialEvents.ordinaryInterest(m)) return original.call(m,r);
        try(var scope=new OrdinaryEvents.Rolled(m)){
            boolean sent=original.call(m,r);
            if(sent)scope.committed(r);
            return sent;
        }
    }
}

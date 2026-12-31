package com.gtl.enhancedcore.mixin.production;

import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.production.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.List;
import org.gtlcore.gtlcore.api.recipe.*;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value=RecipeRunner.class,remap=false,priority=800)
public abstract class RunnerMeterMixin {
    @WrapMethod(method="handleContentsInternal")
    private static boolean production$transfer(IO io,GTRecipe r,IRecipeCapabilityHolder holder,
            Reference2ObjectOpenHashMap<RecipeCapability<?>,List<Object>> list,boolean simulate,
            RecipeCacheStrategy cache,RecipeRunner.InputMatch match,Operation<Boolean> run){
        var capture=simulate ? null : OrdinaryEvents.captureInterested(holder,list);
        boolean ok=run.call(io,r,holder,list,simulate,cache,match);
        if(ok&&capture!=null)OrdinaryEvents.committed(holder,io,capture,r);
        return ok;
    }
}

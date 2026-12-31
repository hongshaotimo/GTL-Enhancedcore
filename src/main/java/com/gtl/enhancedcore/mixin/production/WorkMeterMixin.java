package com.gtl.enhancedcore.mixin.production;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.production.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value=RecipeLogic.class,remap=false,priority=700)
public abstract class WorkMeterMixin {
    @WrapMethod(method="handleRecipeWorking")
    private void production$work(Operation<Void> run){
        var logic=(RecipeLogic)(Object)this;
        if(!ProductionMeter.watching(logic.machine)){run.call();return;}
        int before=logic.getProgress();
        var energy=OrdinaryEvents.localEnergy(logic.machine);
        run.call();
        OrdinaryEvents.work(logic,before,energy);
    }
}

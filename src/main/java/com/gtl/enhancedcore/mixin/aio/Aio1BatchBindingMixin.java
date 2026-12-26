package com.gtl.enhancedcore.mixin.aio;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.aio.Aio1Site;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import com.gtladd.gtladditions.common.data.ParallelData;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Pseudo @Mixin(targets="com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic",remap=false)
public abstract class Aio1BatchBindingMixin {
    @Inject(method="bindMonitorInputs",at=@At("RETURN"))
    private void aio$bind(GTRecipe built,ParallelData rows,CallbackInfoReturnable<GTRecipe> cir){
        if((Object)this instanceof com.gtladd.gtladditions.common.machine.multiblock.controller.OreProcessorMachine.Companion.OreProcessorRecipeLogic logic)
            Aio1Site.bound(logic.getMachine(),cir.getReturnValue(),rows);
    }
}

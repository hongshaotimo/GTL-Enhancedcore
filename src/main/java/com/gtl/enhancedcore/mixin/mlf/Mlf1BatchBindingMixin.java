package com.gtl.enhancedcore.mixin.mlf;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.mlf.Mlf1Site;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import com.gtladd.gtladditions.common.data.ParallelData;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Pseudo @Mixin(targets="com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic",remap=false)
public abstract class Mlf1BatchBindingMixin {
    @Inject(method="bindMonitorInputs",at=@At("RETURN"))
    private void mlf$bind(GTRecipe built,ParallelData rows,CallbackInfoReturnable<GTRecipe> cir){
        if((Object)this instanceof com.gregtechceu.gtceu.api.machine.trait.RecipeLogic logic && logic.getMachine() instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine w)
            Mlf1Site.bound(w,cir.getReturnValue(),rows);
    }
}

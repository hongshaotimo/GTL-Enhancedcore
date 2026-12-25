package com.gtl.enhancedcore.mixin.bsl;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.bsl.Bsl1Site;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import com.gtladd.gtladditions.common.data.ParallelData;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Pseudo @Mixin(targets="com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic",remap=false)
public abstract class Bsl1BatchBindingMixin {
    @Inject(method="bindMonitorInputs",at=@At("RETURN"))
    private void bsl$bind(GTRecipe built,ParallelData rows,CallbackInfoReturnable<GTRecipe> cir){
        if((Object)this instanceof com.gregtechceu.gtceu.api.machine.trait.RecipeLogic logic && logic.getMachine() instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine w)
            Bsl1Site.bound(w,cir.getReturnValue(),rows);
    }
}

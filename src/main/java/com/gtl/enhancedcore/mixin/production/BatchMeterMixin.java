package com.gtl.enhancedcore.mixin.production;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.production.OrdinaryEvents;
import com.gtl.enhancedcore.common.parallelcheck.OrdinaryParallel;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import com.gtladd.gtladditions.common.data.ParallelData;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep counts on the logic, never insert extra fields into the GT recipe or its cache key. */
@Mixin(value=GTLAddMultipleRecipesLogic.class,remap=false)
public abstract class BatchMeterMixin implements OrdinaryEvents.Batch, OrdinaryParallel.Admissions {
    @Unique private OrdinaryParallel.Batch parallelCheck$lines;
    @Unique private GTRecipe production$recipe;
    @Unique private int production$threads;
    @Unique private long production$parallel;
    @Inject(method="bindMonitorInputs",at=@At("RETURN"))
    private void production$bound(GTRecipe recipe,ParallelData data,CallbackInfoReturnable<GTRecipe> cir){
        production$recipe=cir.getReturnValue();production$parallel=0;production$threads=0;
        parallelCheck$lines=OrdinaryParallel.monitor((GTLAddMultipleRecipesLogic)(Object)this,production$recipe);
        int index=0;
        for(long n:data.getParallels()){
            int row=index++;
            if(n<=0)continue;
            if(parallelCheck$lines!=null)parallelCheck$lines.measured(data,row,n);
            production$threads++;
            production$parallel=n>Long.MAX_VALUE-production$parallel?Long.MAX_VALUE:production$parallel+n;
        }
    }
    @Override public OrdinaryParallel.Batch parallelCheck$admissions(GTRecipe r){return production$recipe==r?parallelCheck$lines:null;}
    @Override public int production$threads(GTRecipe r){return production$recipe==r?production$threads:-1;}
    @Override public long production$parallel(GTRecipe r){return production$recipe==r?production$parallel:-1;}
}

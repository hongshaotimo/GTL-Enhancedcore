package com.gtl.enhancedcore.mixin.sbs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.sbs.Sbs1Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Sbs1ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] sbs1$jobs; @Unique private int[] sbs1$elapsed;
 @Unique private long[] sbs1$done; @Unique private BigInteger[] sbs1$debt; @Unique private int sbs1$count;
 @Inject(method="advance",at=@At("HEAD")) private void sbs1$before(List<?> orders,CallbackInfo ci){
    if(!Sbs1Site.ID.equals(machine.getDefinition().getId()))return;
    sbs1$count=0;
    for(var ref:orders){var j=((Sbs1RefAccess)ref).sbs1$job();if(!j.active()||j.halted)continue;
     int i=sbs1$count++;if(sbs1$jobs==null){sbs1$jobs=new IvJob[8];sbs1$elapsed=new int[8];sbs1$done=new long[8];sbs1$debt=new BigInteger[8];}
     if(i==sbs1$jobs.length){int n=2*i;sbs1$jobs=java.util.Arrays.copyOf(sbs1$jobs,n);sbs1$elapsed=java.util.Arrays.copyOf(sbs1$elapsed,n);sbs1$done=java.util.Arrays.copyOf(sbs1$done,n);sbs1$debt=java.util.Arrays.copyOf(sbs1$debt,n);}
     sbs1$jobs[i]=j;sbs1$elapsed[i]=j.elapsed;sbs1$done[i]=j.completedOperations;sbs1$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void sbs1$after(List<?> orders,CallbackInfo ci){
   if(!Sbs1Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<sbs1$count;i++){var j=sbs1$jobs[i];if(j.elapsed>sbs1$elapsed[i]||j.completedOperations>sbs1$done[i]||j.energyLeft.compareTo(sbs1$debt[i])<0){int r=Sbs1Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    sbs1$jobs[i]=null;sbs1$debt[i]=null;}
   sbs1$count=0;if(mask!=0)Sbs1Site.orderProgress(machine,mask);
 }
}

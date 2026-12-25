package com.gtl.enhancedcore.mixin.hlc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.hlc.Hlc1Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvRecipeLogic.class,remap=false)
public abstract class Hlc1ProgressMixin {
 @Unique private IvJob[] hlc1$jobs; @Unique private int[] hlc1$elapsed;
 @Unique private long[] hlc1$done; @Unique private BigInteger[] hlc1$debt; @Unique private int hlc1$count;
 @Inject(method="advance",at=@At("HEAD")) private void hlc1$before(List<?> orders,TieredParallelMachine machine,CallbackInfo ci){
    if(!(machine instanceof HydrothermalLeachingComplexMachine))return;
    hlc1$count=0;
    for(var ref:orders){var j=((Hlc1RefAccess)ref).hlc1$job();if(!j.active()||j.halted)continue;
     int i=hlc1$count++;if(hlc1$jobs==null){hlc1$jobs=new IvJob[8];hlc1$elapsed=new int[8];hlc1$done=new long[8];hlc1$debt=new BigInteger[8];}
     if(i==hlc1$jobs.length){int n=2*i;hlc1$jobs=java.util.Arrays.copyOf(hlc1$jobs,n);hlc1$elapsed=java.util.Arrays.copyOf(hlc1$elapsed,n);hlc1$done=java.util.Arrays.copyOf(hlc1$done,n);hlc1$debt=java.util.Arrays.copyOf(hlc1$debt,n);}
     hlc1$jobs[i]=j;hlc1$elapsed[i]=j.elapsed;hlc1$done[i]=j.completedOperations;hlc1$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void hlc1$after(List<?> orders,TieredParallelMachine machine,CallbackInfo ci){
   if(!(machine instanceof HydrothermalLeachingComplexMachine))return;int mask=0;
   for(int i=0;i<hlc1$count;i++){var j=hlc1$jobs[i];if(j.elapsed>hlc1$elapsed[i]||j.completedOperations>hlc1$done[i]||j.energyLeft.compareTo(hlc1$debt[i])<0){int r=Hlc1Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    hlc1$jobs[i]=null;hlc1$debt[i]=null;}
   hlc1$count=0;for(int r=0;r<2;r++)if((mask&(1<<r))!=0)Hlc1Site.paid(machine,r);
 }
}

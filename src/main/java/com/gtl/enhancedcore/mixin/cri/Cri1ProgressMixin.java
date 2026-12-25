package com.gtl.enhancedcore.mixin.cri;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.cri.Cri1Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Cri1ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] cri1$jobs; @Unique private int[] cri1$elapsed;
 @Unique private long[] cri1$done; @Unique private BigInteger[] cri1$debt; @Unique private int cri1$count;
 @Inject(method="advance",at=@At("HEAD")) private void cri1$before(List<?> orders,CallbackInfo ci){
    if(!Cri1Site.ID.equals(machine.getDefinition().getId()))return;
    cri1$count=0;
    for(var ref:orders){var j=((Cri1RefAccess)ref).cri1$job();if(!j.active()||j.halted)continue;
     int i=cri1$count++;if(cri1$jobs==null){cri1$jobs=new IvJob[8];cri1$elapsed=new int[8];cri1$done=new long[8];cri1$debt=new BigInteger[8];}
     if(i==cri1$jobs.length){int n=2*i;cri1$jobs=java.util.Arrays.copyOf(cri1$jobs,n);cri1$elapsed=java.util.Arrays.copyOf(cri1$elapsed,n);cri1$done=java.util.Arrays.copyOf(cri1$done,n);cri1$debt=java.util.Arrays.copyOf(cri1$debt,n);}
     cri1$jobs[i]=j;cri1$elapsed[i]=j.elapsed;cri1$done[i]=j.completedOperations;cri1$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void cri1$after(List<?> orders,CallbackInfo ci){
   if(!Cri1Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<cri1$count;i++){var j=cri1$jobs[i];if(j.elapsed>cri1$elapsed[i]||j.completedOperations>cri1$done[i]||j.energyLeft.compareTo(cri1$debt[i])<0){int r=Cri1Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    cri1$jobs[i]=null;cri1$debt[i]=null;}
   cri1$count=0;if(mask!=0)Cri1Site.orderProgress(machine,mask);
 }
}

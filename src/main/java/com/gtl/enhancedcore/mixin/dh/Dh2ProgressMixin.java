package com.gtl.enhancedcore.mixin.dh;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.dh.Dh2Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Dh2ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] dh2$jobs; @Unique private int[] dh2$elapsed;
 @Unique private long[] dh2$done; @Unique private BigInteger[] dh2$debt; @Unique private int dh2$count;
 @Inject(method="advance",at=@At("HEAD")) private void dh2$before(List<?> orders,CallbackInfo ci){
    if(!Dh2Site.ID.equals(machine.getDefinition().getId()))return;
    dh2$count=0;
    for(var ref:orders){var j=((Dh2RefAccess)ref).dh2$job();if(!j.active()||j.halted)continue;
     int i=dh2$count++;if(dh2$jobs==null){dh2$jobs=new IvJob[8];dh2$elapsed=new int[8];dh2$done=new long[8];dh2$debt=new BigInteger[8];}
     if(i==dh2$jobs.length){int n=2*i;dh2$jobs=java.util.Arrays.copyOf(dh2$jobs,n);dh2$elapsed=java.util.Arrays.copyOf(dh2$elapsed,n);dh2$done=java.util.Arrays.copyOf(dh2$done,n);dh2$debt=java.util.Arrays.copyOf(dh2$debt,n);}
     dh2$jobs[i]=j;dh2$elapsed[i]=j.elapsed;dh2$done[i]=j.completedOperations;dh2$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void dh2$after(List<?> orders,CallbackInfo ci){
   if(!Dh2Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<dh2$count;i++){var j=dh2$jobs[i];if(j.elapsed>dh2$elapsed[i]||j.completedOperations>dh2$done[i]||j.energyLeft.compareTo(dh2$debt[i])<0){int r=Dh2Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    dh2$jobs[i]=null;dh2$debt[i]=null;}
   dh2$count=0;if(mask!=0)Dh2Site.orderProgress(machine,mask);
 }
}

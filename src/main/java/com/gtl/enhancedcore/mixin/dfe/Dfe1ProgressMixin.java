package com.gtl.enhancedcore.mixin.dfe;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.dfe.Dfe1Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Dfe1ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] dfe1$jobs; @Unique private int[] dfe1$elapsed;
 @Unique private long[] dfe1$done; @Unique private BigInteger[] dfe1$debt; @Unique private int dfe1$count;
 @Inject(method="advance",at=@At("HEAD")) private void dfe1$before(List<?> orders,CallbackInfo ci){
    if(!Dfe1Site.ID.equals(machine.getDefinition().getId()))return;
    dfe1$count=0;
    for(var ref:orders){var j=((Dfe1RefAccess)ref).dfe1$job();if(!j.active()||j.halted)continue;
     int i=dfe1$count++;if(dfe1$jobs==null){dfe1$jobs=new IvJob[8];dfe1$elapsed=new int[8];dfe1$done=new long[8];dfe1$debt=new BigInteger[8];}
     if(i==dfe1$jobs.length){int n=2*i;dfe1$jobs=java.util.Arrays.copyOf(dfe1$jobs,n);dfe1$elapsed=java.util.Arrays.copyOf(dfe1$elapsed,n);dfe1$done=java.util.Arrays.copyOf(dfe1$done,n);dfe1$debt=java.util.Arrays.copyOf(dfe1$debt,n);}
     dfe1$jobs[i]=j;dfe1$elapsed[i]=j.elapsed;dfe1$done[i]=j.completedOperations;dfe1$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void dfe1$after(List<?> orders,CallbackInfo ci){
   if(!Dfe1Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<dfe1$count;i++){var j=dfe1$jobs[i];if(j.elapsed>dfe1$elapsed[i]||j.completedOperations>dfe1$done[i]||j.energyLeft.compareTo(dfe1$debt[i])<0){int r=Dfe1Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    dfe1$jobs[i]=null;dfe1$debt[i]=null;}
   dfe1$count=0;if(mask!=0)Dfe1Site.orderProgress(machine,mask);
 }
}

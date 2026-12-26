package com.gtl.enhancedcore.mixin.mga;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.mga.Mga1Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Mga1ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] mga1$jobs; @Unique private int[] mga1$elapsed;
 @Unique private long[] mga1$done; @Unique private BigInteger[] mga1$debt; @Unique private int mga1$count;
 @Inject(method="advance",at=@At("HEAD")) private void mga1$before(List<?> orders,CallbackInfo ci){
    if(!Mga1Site.ID.equals(machine.getDefinition().getId()))return;
    mga1$count=0;
    for(var ref:orders){var j=((Mga1RefAccess)ref).mga1$job();if(!j.active()||j.halted)continue;
     int i=mga1$count++;if(mga1$jobs==null){mga1$jobs=new IvJob[8];mga1$elapsed=new int[8];mga1$done=new long[8];mga1$debt=new BigInteger[8];}
     if(i==mga1$jobs.length){int n=2*i;mga1$jobs=java.util.Arrays.copyOf(mga1$jobs,n);mga1$elapsed=java.util.Arrays.copyOf(mga1$elapsed,n);mga1$done=java.util.Arrays.copyOf(mga1$done,n);mga1$debt=java.util.Arrays.copyOf(mga1$debt,n);}
     mga1$jobs[i]=j;mga1$elapsed[i]=j.elapsed;mga1$done[i]=j.completedOperations;mga1$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void mga1$after(List<?> orders,CallbackInfo ci){
   if(!Mga1Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<mga1$count;i++){var j=mga1$jobs[i];if(j.elapsed>mga1$elapsed[i]||j.completedOperations>mga1$done[i]||j.energyLeft.compareTo(mga1$debt[i])<0){int r=Mga1Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    mga1$jobs[i]=null;mga1$debt[i]=null;}
   mga1$count=0;if(mask!=0)Mga1Site.orderProgress(machine,mask);
 }
}

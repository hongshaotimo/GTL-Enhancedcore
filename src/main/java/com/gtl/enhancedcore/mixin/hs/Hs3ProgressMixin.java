package com.gtl.enhancedcore.mixin.hs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.hs.Hs3Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Hs3ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] hs3$jobs; @Unique private int[] hs3$elapsed;
 @Unique private long[] hs3$done; @Unique private BigInteger[] hs3$debt; @Unique private int hs3$count;
 @Inject(method="advance",at=@At("HEAD")) private void hs3$before(List<?> orders,CallbackInfo ci){
    if(!Hs3Site.ID.equals(machine.getDefinition().getId()))return;
    hs3$count=0;
    for(var ref:orders){var j=((Hs3RefAccess)ref).hs3$job();if(!j.active()||j.halted)continue;
     int i=hs3$count++;if(hs3$jobs==null){hs3$jobs=new IvJob[8];hs3$elapsed=new int[8];hs3$done=new long[8];hs3$debt=new BigInteger[8];}
     if(i==hs3$jobs.length){int n=2*i;hs3$jobs=java.util.Arrays.copyOf(hs3$jobs,n);hs3$elapsed=java.util.Arrays.copyOf(hs3$elapsed,n);hs3$done=java.util.Arrays.copyOf(hs3$done,n);hs3$debt=java.util.Arrays.copyOf(hs3$debt,n);}
     hs3$jobs[i]=j;hs3$elapsed[i]=j.elapsed;hs3$done[i]=j.completedOperations;hs3$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void hs3$after(List<?> orders,CallbackInfo ci){
   if(!Hs3Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<hs3$count;i++){var j=hs3$jobs[i];if(j.elapsed>hs3$elapsed[i]||j.completedOperations>hs3$done[i]||j.energyLeft.compareTo(hs3$debt[i])<0){int r=Hs3Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    hs3$jobs[i]=null;hs3$debt[i]=null;}
   hs3$count=0;if(mask!=0)Hs3Site.orderProgress(machine,mask);
 }
}

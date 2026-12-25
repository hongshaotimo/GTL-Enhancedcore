package com.gtl.enhancedcore.mixin.fef;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.fef.Fef1Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Fef1ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] fef1$jobs; @Unique private int[] fef1$elapsed;
 @Unique private long[] fef1$done; @Unique private BigInteger[] fef1$debt; @Unique private int fef1$count;
 @Inject(method="advance",at=@At("HEAD")) private void fef1$before(List<?> orders,CallbackInfo ci){
    if(!Fef1Site.ID.equals(machine.getDefinition().getId()))return;
    fef1$count=0;
    for(var ref:orders){var j=((Fef1RefAccess)ref).fef1$job();if(!j.active()||j.halted)continue;
     int i=fef1$count++;if(fef1$jobs==null){fef1$jobs=new IvJob[8];fef1$elapsed=new int[8];fef1$done=new long[8];fef1$debt=new BigInteger[8];}
     if(i==fef1$jobs.length){int n=2*i;fef1$jobs=java.util.Arrays.copyOf(fef1$jobs,n);fef1$elapsed=java.util.Arrays.copyOf(fef1$elapsed,n);fef1$done=java.util.Arrays.copyOf(fef1$done,n);fef1$debt=java.util.Arrays.copyOf(fef1$debt,n);}
     fef1$jobs[i]=j;fef1$elapsed[i]=j.elapsed;fef1$done[i]=j.completedOperations;fef1$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void fef1$after(List<?> orders,CallbackInfo ci){
   if(!Fef1Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<fef1$count;i++){var j=fef1$jobs[i];if(j.elapsed>fef1$elapsed[i]||j.completedOperations>fef1$done[i]||j.energyLeft.compareTo(fef1$debt[i])<0){int r=Fef1Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    fef1$jobs[i]=null;fef1$debt[i]=null;}
   fef1$count=0;if(mask!=0)Fef1Site.orderProgress(machine,mask);
 }
}

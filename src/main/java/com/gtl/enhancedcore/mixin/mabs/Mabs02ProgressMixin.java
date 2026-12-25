package com.gtl.enhancedcore.mixin.mabs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.machine.*;
import com.gtl.enhancedcore.common.mabs.Mabs02Site;
import java.math.BigInteger;
import java.util.List;
/** Read-only per-order progress. No redirection, setters, output matching, capped UI samples or generic WORKING heuristic. */
@Mixin(value=IvNativeEngine.class,remap=false)
public abstract class Mabs02ProgressMixin {
 @Shadow @Final private com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine;
 @Unique private IvJob[] mabs02$jobs; @Unique private int[] mabs02$elapsed;
 @Unique private long[] mabs02$done; @Unique private BigInteger[] mabs02$debt; @Unique private int mabs02$count;
 @Inject(method="advance",at=@At("HEAD")) private void mabs02$before(List<?> orders,CallbackInfo ci){
    if(!Mabs02Site.ID.equals(machine.getDefinition().getId()))return;
    mabs02$count=0;
    for(var ref:orders){var j=((Mabs02RefAccess)ref).mabs02$job();if(!j.active()||j.halted)continue;
     int i=mabs02$count++;if(mabs02$jobs==null){mabs02$jobs=new IvJob[8];mabs02$elapsed=new int[8];mabs02$done=new long[8];mabs02$debt=new BigInteger[8];}
     if(i==mabs02$jobs.length){int n=2*i;mabs02$jobs=java.util.Arrays.copyOf(mabs02$jobs,n);mabs02$elapsed=java.util.Arrays.copyOf(mabs02$elapsed,n);mabs02$done=java.util.Arrays.copyOf(mabs02$done,n);mabs02$debt=java.util.Arrays.copyOf(mabs02$debt,n);}
     mabs02$jobs[i]=j;mabs02$elapsed[i]=j.elapsed;mabs02$done[i]=j.completedOperations;mabs02$debt[i]=j.energyLeft;}
 }
 @Inject(method="advance",at=@At("RETURN")) private void mabs02$after(List<?> orders,CallbackInfo ci){
   if(!Mabs02Site.ID.equals(machine.getDefinition().getId()))return;int mask=0;
   for(int i=0;i<mabs02$count;i++){var j=mabs02$jobs[i];if(j.elapsed>mabs02$elapsed[i]||j.completedOperations>mabs02$done[i]||j.energyLeft.compareTo(mabs02$debt[i])<0){int r=Mabs02Site.route(j.recipe);if(r>=0)mask|=1<<r;}
    mabs02$jobs[i]=null;mabs02$debt[i]=null;}
   mabs02$count=0;if(mask!=0)Mabs02Site.orderProgress(machine,mask);
 }
}

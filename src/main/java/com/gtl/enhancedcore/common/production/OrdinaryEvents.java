package com.gtl.enhancedcore.common.production;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.machine.multiblock.*;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gtl.enhancedcore.common.recipe.GridEnergyInputs;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeLogic;
import com.gtladd.gtladditions.api.machine.logic.GTLAddMultipleRecipesLogic;
import java.math.BigInteger;
import java.util.*;
import org.gtlcore.gtlcore.common.machine.trait.MultipleRecipesLogic;

/** Observe the post-roll list before handlers mutate it. No ingredient reconstruction for ambiguous tags. */
public final class OrdinaryEvents {
    private OrdinaryEvents(){}
    public interface Batch {
        long production$parallel(GTRecipe r);
        int production$threads(GTRecipe r);
    }
    public record Material(Map<AEKey,Long> amounts,boolean unknown){}
    public static Material capture(Map<RecipeCapability<?>,List<Object>> list) {
        var values=new LinkedHashMap<AEKey,Long>();
        boolean unknown=false;
        try{
            for(var e:list.entrySet()){
                if(e.getKey()!=ItemRecipeCapability.CAP&&e.getKey()!=FluidRecipeCapability.CAP)continue;
                for(var raw:e.getValue()){
                    var mat=ProductionRoutes.material(e.getKey(),new Content(raw,10000,10000,0,null,null));
                    if(mat==null||mat.variants().size()!=1){unknown=true;continue;}
                    values.merge(mat.variants().getFirst(),mat.amount(),Math::addExact);
                }
            }
        }catch(RuntimeException unrecognized){unknown=true;}
        return new Material(values,unknown);
    }
    /** Outside an active meter, never snapshot a complete recipe just for a single key. */
    public static Material captureInterested(Object machine, Map<RecipeCapability<?>,List<Object>> raw) {
        if (ProductionMeter.watching(machine)) return capture(raw);
        if (!com.gtl.enhancedcore.common.materialtrace.MaterialEvents.ordinaryInterest(machine)) return null;
        Map<AEKey,Long> selected = null;
        boolean unknown = false;
        try {
            for (var group : raw.entrySet()) {
                var capability = group.getKey();
                if (capability != ItemRecipeCapability.CAP && capability != FluidRecipeCapability.CAP) continue;
                for (var value : group.getValue()) {
                    AEKey key;
                    long amount;
                    if (capability == ItemRecipeCapability.CAP) {
                        var ingredient = ItemRecipeCapability.CAP.of(value);
                        var options = ingredient.getItems();
                        if (options.length != 1 || options[0].isEmpty()) { unknown = true; continue; }
                        key = appeng.api.stacks.AEItemKey.of(options[0]);
                        amount = com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs.itemAmount(ingredient);
                    } else {
                        var fluid = FluidRecipeCapability.CAP.of(value);
                        var options = fluid.getStacks();
                        if (options.length != 1 || options[0].isEmpty()) { unknown = true; continue; }
                        key = com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs.fluidKey(options[0]);
                        amount = fluid.getAmount();
                    }
                    if (key == null || amount <= 0 || !com.gtl.enhancedcore.common.materialtrace.MaterialEvents.ordinaryKey(machine,key)) continue;
                    if (selected == null) selected = new HashMap<>(2);
                    selected.merge(key,amount,Math::addExact);
                }
            }
        } catch (RuntimeException unavailable) { unknown = true; }
        return selected == null ? null : new Material(selected,unknown);
    }
    private static final ThreadLocal<Rolled> finish=new ThreadLocal<>();
    public static final class Rolled implements AutoCloseable {
        private final Object machine;
        private final Rolled outer;
        private Material material;
        public Rolled(Object machine){this.machine=machine;outer=finish.get();finish.set(this);}
        public void committed(GTRecipe recipe){
            if (material != null) com.gtl.enhancedcore.common.materialtrace.MaterialEvents.ordinary(machine, recipe, false, material);
            if(material==null)ProductionMeter.ordinary(machine,false,Map.of(),!recipe.outputs.isEmpty());
            else ProductionMeter.ordinary(machine,false,material.amounts,material.unknown);
        }
        @Override public void close(){if(outer==null)finish.remove();else finish.set(outer);}
    }
    public static void committed(Object m,IO io,Material mat,GTRecipe recipe){
        if (io == IO.IN) com.gtl.enhancedcore.common.materialtrace.MaterialEvents.ordinary(m, recipe, true, mat);
        committed(m,io,mat);
    }
    /** Preserve callers compiled before recipe attribution. They can report only the original meter facts. */
    public static void committed(Object m,IO io,Material mat){
        if(io==IO.OUT){
            var scope=finish.get();
            if(scope!=null&&scope.machine==m)scope.material=mat;
        }else if(io==IO.IN&&(!mat.amounts.isEmpty()||mat.unknown))ProductionMeter.ordinary(m,true,mat.amounts,mat.unknown);
    }
    public static BigInteger localEnergy(Object m){
        if(!(m instanceof WorkableElectricMultiblockMachine e)||GridEnergyInputs.find(e)!=null)return null;
        BigInteger n=BigInteger.ZERO;
        for(var container:GridEnergyInputs.energyInputs(e))n=n.add(BigInteger.valueOf(container.getEnergyStored()));
        return n;
    }
    public static void work(RecipeLogic logic,int before,BigInteger stored){
        var m=logic.machine;
        if(!(m instanceof WorkableMultiblockMachine)||logic.getLastRecipe()==null)return;
        var r=logic.getLastRecipe();
        var after=stored==null?null:localEnergy(m);
        BigInteger paid=after==null?BigInteger.ZERO:stored.subtract(after);
        if(paid.signum()!=0)ProductionMeter.debit(m,paid);
        if(logic.getProgress()<=before)return;
        long parallel=r.data.contains("gtlcore:actual_parallels")?r.data.getLong("gtlcore:actual_parallels"):r.parallels;
        int threads=1;
        if(logic instanceof Batch batch){
            threads=batch.production$threads(r);parallel=batch.production$parallel(r);
        }else if(logic instanceof MultipleRecipesLogic)threads=-1;
        if(paid.signum()==0&&RecipeHelper.getInputEUt(r)>0)ProductionMeter.unverifiedEnergy(m);
        ProductionMeter.advanced(m,m,parallel==0?-1:parallel,threads,BigInteger.ZERO);
        com.gtl.enhancedcore.common.parallelcheck.OrdinaryParallel.measuredWork(logic,r,paid,stored!=null&&after!=null);
    }
}

package com.gtl.enhancedcore.common.production;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** All server choices are resolved by type + recipe ID. Caches never hold mutable machine inventories. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class ProductionRoutes {
    private ProductionRoutes(){}
    private static final Map<GTRecipeType,Map<ResourceLocation,GTRecipe>> catalog=new IdentityHashMap<>();
    static long revision;
    @SubscribeEvent public static void sync(OnDatapackSyncEvent event){if(event.getPlayer()==null)clear();}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){clear();}
    private static void clear(){catalog.clear();revision++;}
    static Map<ResourceLocation,GTRecipe> recipes(WorkableMultiblockMachine m,GTRecipeType type){
        return catalog.computeIfAbsent(type,t->{
            Map<ResourceLocation,GTRecipe> map=new LinkedHashMap<>();
            for(var recipe:IvBuffers.recipes(m.getLevel(),t))map.put(recipe.id,recipe);
            return map;
        });
    }
    static GTRecipe resolve(WorkableMultiblockMachine m,String type,String recipe){
        var id=ResourceLocation.tryParse(recipe);
        if(id!=null)for(var t:m.getRecipeTypes())if(t.registryName.toString().equals(type))return recipes(m,t).get(id);
        return null;
    }
    record Material(List<AEKey> variants,long amount,boolean fixed) {}
    static Material material(RecipeCapability<?> cap,Content c){
        Set<AEKey> keys=new LinkedHashSet<>();
        long n;
        if(cap==ItemRecipeCapability.CAP){
            var ingredient=ItemRecipeCapability.CAP.of(c.content);
            n=IvRecipeInputs.itemAmount(ingredient);
            for(var stack:ingredient.getItems())if(!stack.isEmpty())keys.add(AEItemKey.of(stack));
        }else if(cap==FluidRecipeCapability.CAP){
            var ingredient=FluidRecipeCapability.CAP.of(c.content).copy();
            n=ingredient.getAmount();
            for(var stack:ingredient.getStacks())if(!stack.isEmpty())keys.add(IvRecipeInputs.fluidKey(stack));
        }else return null;
        return keys.isEmpty()||n<=0?null:new Material(List.copyOf(keys),n,c.chance==0);
    }
    /** Only an unambiguous fixed condition is reported as such. No recipe or handler is executed. */
    public static boolean fixedOnly(GTRecipe recipe, AEKey key) {
        boolean fixed = false;
        for (var e : recipe.inputs.entrySet()) {
            for (var part : e.getValue()) {
                var m = material(e.getKey(), part);
                if (m == null || !m.variants().contains(key)) continue;
                if (!m.fixed()) return false;
                fixed = true;
            }
        }
        return fixed;
    }
    static List<Material> inputs(GTRecipe r){
        List<Material> needs=new ArrayList<>();
        r.inputs.forEach((cap,list)->list.forEach(c->{
            var material=material(cap,c);
            if(material!=null)needs.add(material);
        }));
        return needs;
    }
    record Output(AEKey key,long amount,boolean chance) {}
    static List<Output> outputs(GTRecipe r){
        List<Output> out=new ArrayList<>();
        r.outputs.forEach((cap,list)->list.forEach(c->{
            var material=material(cap,c);
            if(material!=null&&c.chance>0)out.add(new Output(material.variants.getFirst(),material.amount,c.chance<c.maxChance));
        }));
        return out;
    }
    static long guaranteed(GTRecipe r,AEKey key) {
        long n=0;
        for(var output:outputs(r))if(!output.chance&&key.equals(output.key))n=Math.addExact(n,output.amount);
        return n;
    }
    // A missing catalyst is diagnosable. Never pass this weaker selection test to order admission.
    static boolean candidate(GTRecipe r,MEPatternBufferPartMachine buffer,int slot,IvBuffers.Reference ref){
        if(ref==null||!IvPatternAdmission.allowsType(ref.types(),r.recipeType.registryName))return false;
        if(matches(r,buffer,slot,ref))return true;
        boolean missingFixed=false;
        for(var need:inputs(r)){
            if(need.fixed()){
                missingFixed=true;
                if(need.variants().stream().anyMatch(IvBuffers::isCircuit)&&ref.fixed().keySet().stream().anyMatch(IvBuffers::isCircuit)
                        &&need.variants().stream().noneMatch(ref.fixed()::containsKey))return false;
                continue;
            }
            long needLeft=need.amount();
            for(var key:need.variants())needLeft-=Math.min(needLeft,ref.inputs().getOrDefault(key,0L));
            if(needLeft>0)return false;
        }
        return missingFixed&&!ref.outputs().isEmpty();
    }
    static boolean matches(GTRecipe r,MEPatternBufferPartMachine buffer,int slot,IvBuffers.Reference ref){
        if(ref==null||!IvPatternAdmission.allowsType(ref.types(),r.recipeType.registryName))return false;
        var fixed=IvPatternAdmission.virtualStock(IvBuffers.virtual(buffer,slot),ref.fixed(),IvBuffers::isCircuit);
        return IvRecipeInputs.patternOperations(r,ref.inputs(),fixed,ref.outputs())>0;
    }
    static boolean supported(WorkableMultiblockMachine m,GTRecipe r){
        return r!=null&&r.duration>0&&IvBuffers.supported(r,m)&&IvRecipeInputs.hasConsumedInputs(r)
                &&RecipeHelper.getInputEUt(r)>0;
    }
}

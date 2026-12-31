package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.capability.recipe.*;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.*;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

/** Rebuilt on the server after a data reload. No writes to the recipe manager or its ingredients. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class OreCatalog {
    private static OreCatalog current;
    @SubscribeEvent public static void sync(OnDatapackSyncEvent e) { if(e.getPlayer()==null) current=null; }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { current=null; }
    static OreCatalog get(ServerLevel level) {
        if(current==null) current=new OreCatalog(level);
        return current;
    }
    private final Map<Item,List<Route>> recipes=new IdentityHashMap<>();
    final List<AEItemKey> orePrimaries;
    private final Map<Item,Boolean> classification=new IdentityHashMap<>();
    // GTL removes some vanilla entries from forge:ores. Preserve the actual ore blocks only.
    private static final Set<Item> VANILLA_ORES=Set.of(
            Items.IRON_ORE,Items.DEEPSLATE_IRON_ORE,Items.GOLD_ORE,Items.DEEPSLATE_GOLD_ORE,
            Items.COPPER_ORE,Items.DEEPSLATE_COPPER_ORE,Items.COAL_ORE,Items.DEEPSLATE_COAL_ORE,
            Items.REDSTONE_ORE,Items.DEEPSLATE_REDSTONE_ORE,Items.LAPIS_ORE,Items.DEEPSLATE_LAPIS_ORE,
            Items.DIAMOND_ORE,Items.DEEPSLATE_DIAMOND_ORE,Items.EMERALD_ORE,Items.DEEPSLATE_EMERALD_ORE,
            Items.NETHER_GOLD_ORE,Items.NETHER_QUARTZ_ORE,Items.ANCIENT_DEBRIS);
    boolean accepts(AEItemKey k) {return accepts(k.getItem());}
    private boolean accepts(Item input) {
        return classification.computeIfAbsent(input, item -> {
            var prefix=ChemicalHelper.getPrefix(item);
            if(prefix==TagPrefix.rawOreBlock || prefix==TagPrefix.crushed || prefix==TagPrefix.crushedPurified
                    || prefix==TagPrefix.crushedRefined) return false;
            var stack=item.getDefaultInstance();
            return VANILLA_ORES.contains(item) || prefix==TagPrefix.rawOre || prefix==TagPrefix.ore || (prefix!=null && TagPrefix.ORES.containsKey(prefix))
                    || stack.is(Tags.Items.RAW_MATERIALS) || stack.is(Tags.Items.ORES);
        });
    }
    List<Route> forKey(AEItemKey k) {
        return recipes.getOrDefault(k.getItem(),List.of());
    }
    final OreLookup.Index reverse=new OreLookup.Index();
    List<Route> valid(AEItemKey key) {
        return forKey(key).stream().filter(r->r.input().test(key.toStack((int)r.consume()))).toList();
    }
    record Product(AEKey key,long amount,Content content,boolean gem) {
        double probability(int tier,GTRecipe recipe) {
            if(content.maxChance<=0 || content.chance>=content.maxChance)return 1;
            int boosted=recipe.recipeType.getChanceFunction().getBoostedChance(content,
                    RecipeHelper.getRecipeEUtTier(recipe),tier);
            return Math.clamp((double)boosted/content.maxChance,0,1);
        }
    }
    record Route(GTRecipe recipe, Ingredient input, long consume, int circuit, Map<AEFluidKey,Long> fluids,
                 List<Product> outputs, long energy, int voltage) {
        double score(int policy,int tier) {
            double total=0;
            if(policy==5) return -((double)energy+fluids.values().stream().mapToDouble(q->q*10d).sum())/consume;
            for(int i=0;i<outputs.size();i++){
                Product p=outputs.get(i);
                double amount=p.amount*p.probability(tier,recipe)/consume;
                total+=amount*switch(policy){case 2->i==0?100:0;case 3->i==0?0:1;
                    case 4->p.gem?1000:0.01;default->1;};
            }
            return total;
        }
    }
    private static long amount(Content c,ItemStack stack) {
        return c.getContent() instanceof LongIngredient l?l.getActualAmount():
                c.getContent() instanceof SizedIngredient s?s.getAmount():stack.getCount();
    }
    private OreCatalog(ServerLevel level) {
        int usable=0,ignored=0;
        var list=level.getServer().getRecipeManager().getAllRecipesFor(GTLRecipeTypes.INTEGRATED_ORE_PROCESSOR);
        for(GTRecipe recipe:list){
            Route route=read(recipe);
            if(route==null){ignored++;continue;}
            Set<Item> seen=Collections.newSetFromMap(new IdentityHashMap<>());
            for(var stack:route.input.getItems()){
                if(stack.isEmpty()||!seen.add(stack.getItem())||!accepts(AEItemKey.of(stack)))continue;
                recipes.computeIfAbsent(stack.getItem(),i->new ArrayList<>()).add(route);
            }
            usable++;
        }
        recipes.values().forEach(v->v.sort(Comparator.comparingInt(Route::circuit).thenComparing(k->k.recipe.id)));
        orePrimaries=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValues().stream()
                .filter(this::accepts).map(item->AEItemKey.of(item)).filter(Objects::nonNull).toList();
        for(var key:orePrimaries)reverse.register(this,key);
        for(var routes:recipes.values())for(var route:routes)for(var stack:route.input().getItems())
            if(!stack.isEmpty()&&stack.hasTag()&&accepts(stack.getItem()))reverse.register(this,AEItemKey.of(stack));
        GTLEnhancedcore.LOGGER.info("ME Ore Center: {} routes, {} input items, {} unsupported recipes",usable,recipes.size(),ignored);
    }
    private static boolean unsupported(RecipeCapability<?> key) {
        return key!=ItemRecipeCapability.CAP && key!=FluidRecipeCapability.CAP;
    }
    // Do not silently skip special catalysts, continuous inputs or outputs from addon recipes.
    private Route read(GTRecipe r) {
        if(r.inputs.keySet().stream().anyMatch(OreCatalog::unsupported) ||
                r.outputs.keySet().stream().anyMatch(OreCatalog::unsupported) || !r.tickOutputs.isEmpty()
                || r.tickInputs.keySet().stream().anyMatch(k->k!=EURecipeCapability.CAP)) return null;
        Ingredient in=null;long count=0;int circuit=0;
        Map<AEFluidKey,Long> fluids=new LinkedHashMap<>();
        List<Product> out=new ArrayList<>();
        for(Content c:r.getInputContents(ItemRecipeCapability.CAP)){
            var ingredient=ItemRecipeCapability.CAP.of(c.getContent());
            var stacks=ingredient.getItems();if(stacks.length==0)return null;
            var first=stacks[0];
            if(IntCircuitBehaviour.isIntegratedCircuit(first)){
                circuit=IntCircuitBehaviour.getCircuitConfiguration(first);
            }else{
                if(in!=null||c.chance<c.maxChance)return null;
                in=ingredient;count=amount(c,first);
            }
        }
        if(in==null||count<=0||count>Integer.MAX_VALUE)return null;
        for(Content c:r.getOutputContents(ItemRecipeCapability.CAP)){
            var result=ItemRecipeCapability.CAP.of(c.getContent()).getItems();
            if(result.length==0||result[0].isEmpty())return null;
            var key=AEItemKey.of(result[0]);
            if(accepts(key))return null;
            out.add(new Product(key,amount(c,result[0]),c,result[0].is(Tags.Items.GEMS)));
        }
        for(int i=0;i<2;i++){
            for(Content c:i==0?r.getInputContents(FluidRecipeCapability.CAP):r.getOutputContents(FluidRecipeCapability.CAP)){
                var f=FluidRecipeCapability.CAP.of(c.getContent());
                var fs=f.getStacks();
                if(fs.length==0 || fs[0].isEmpty() || f.getAmount()<=0)return null;
                var key=AEFluidKey.of(fs[0].getFluid(),fs[0].getTag());
                if(i==0){
                    if(c.chance<c.maxChance)return null;
                    fluids.merge(key,f.getAmount(),Math::addExact);
                } else out.add(new Product(key,f.getAmount(),c,false));
            }
        }
        long eut=RecipeHelper.getInputEUt(r);
        if(out.isEmpty() || eut<=0 || r.duration<=0 || eut>Long.MAX_VALUE/r.duration)return null;
        return new Route(r,in,count,circuit,Map.copyOf(fluids),List.copyOf(out),eut*r.duration,RecipeHelper.getRecipeEUtTier(r));
    }
}

package com.gtl.enhancedcore.client.tooltip;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeCapabilities;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** Derived exclusively from the current synchronized GT recipe table. No recipe writes or fixed product list. */
public final class DroneFirstProducts {
    public static final int TIERS=6;
    public record Product(boolean fluid, ResourceLocation id) {}
    public record Row(ResourceLocation recipeType, Product product, List<Integer> circuits,
                      boolean unnumbered, Set<ResourceLocation> recipes) {}
    public record Snapshot(List<List<Row>> tiers, int productionRecipes) {
        public List<Row> at(int tier) {
            return tier>=1&&tier<=TIERS?tiers.get(tier-1):List.of();
        }
    }
    private record Key(int tier, ResourceLocation recipeType, Product product) {}
    private static final class Route {
        final TreeSet<Integer> circuits=new TreeSet<>();
        final Set<ResourceLocation> recipes=new HashSet<>();
        boolean unnumbered;
    }

    public static int droneTier(ItemStack stack) {
        if(stack.isEmpty())return 0;
        var id=ForgeRegistries.ITEMS.getKey(stack.getItem());
        if(id==null||!id.getNamespace().equals("kubejs"))return 0;
        return switch(id.getPath()){
            case "space_drone_mk1"->1;case "space_drone_mk2"->2;case "space_drone_mk3"->3;
            case "space_drone_mk4"->4;case "space_drone_mk5"->5;case "space_drone_mk6"->6;
            default->0;
        };
    }

    /** A required reusable drone catalyst, not a consumed upgrade ingredient.
     * Alternatives composed exclusively of drones use their lowest available tier;
     * several required drone slots use the maximum of their respective minima. */
    private static int catalystTier(List<Content> inputs) {
        int required=0;
        for(var c:inputs){
            if(c.chance!=0||!(c.content instanceof Ingredient ingredient))continue;
            int min=TIERS+1;
            for(var stack:ingredient.getItems()){
                if(stack.isEmpty())continue;
                int tier=droneTier(stack);
                if(tier==0){min=TIERS+1;break;}
                min=Math.min(min,tier);
            }
            if(min<=TIERS)required=Math.max(required,min);
        }
        return required;
    }

    private static void circuits(List<Content> inputs,Set<Integer> out) {
        for(var c:inputs){
            if(!(c.content instanceof Ingredient ingredient))continue;
            for(var stack:ingredient.getItems()){
                if(!stack.isEmpty()&&IntCircuitBehaviour.isIntegratedCircuit(stack))
                    out.add(IntCircuitBehaviour.getCircuitConfiguration(stack));
            }
        }
    }
    private static boolean realOutput(Content c){return c.chance>0||c.tierChanceBoost>0;}
    private static void items(List<Content> contents,Set<Product> out) {
        for(var c:contents){
            if(!realOutput(c)||!(c.content instanceof Ingredient ingredient))continue;
            for(var stack:ingredient.getItems()){
                if(stack.isEmpty())continue;var id=ForgeRegistries.ITEMS.getKey(stack.getItem());
                if(id!=null)out.add(new Product(false,id));
            }
        }
    }
    private static void fluids(List<Content> contents,Set<Product> out) {
        for(var c:contents){
            if(!realOutput(c)||!(c.content instanceof FluidIngredient ingredient))continue;
            for(var stack:ingredient.getStacks()){
                if(stack.isEmpty())continue;var id=ForgeRegistries.FLUIDS.getKey(stack.getFluid());
                if(id!=null)out.add(new Product(true,id));
            }
        }
    }

    public static Snapshot build(Collection<? extends Recipe<?>> recipes) {
        Map<Product,Integer> firstTier=new HashMap<>();
        Map<Key,Route> routes=new HashMap<>();
        Set<ResourceLocation> counted=new HashSet<>();
        for(var recipe:recipes){
            if(!(recipe instanceof GTRecipe r))continue;
            var input=r.getInputContents(GTRecipeCapabilities.ITEM);
            var tickInput=r.getTickInputContents(GTRecipeCapabilities.ITEM);
            int tier=Math.max(catalystTier(input),catalystTier(tickInput));
            if(tier==0)continue;
            Set<Product> output=new HashSet<>();
            items(r.getOutputContents(GTRecipeCapabilities.ITEM),output);
            items(r.getTickOutputContents(GTRecipeCapabilities.ITEM),output);
            fluids(r.getOutputContents(GTRecipeCapabilities.FLUID),output);
            fluids(r.getTickOutputContents(GTRecipeCapabilities.FLUID),output);
            if(output.isEmpty())continue;
            Set<Integer> cs=new TreeSet<>();
            circuits(input,cs);circuits(tickInput,cs);
            counted.add(r.id);
            for(var product:output){
                firstTier.merge(product,tier,Math::min);
                var row=routes.computeIfAbsent(new Key(tier,r.recipeType.registryName,product),k->new Route());
                row.circuits.addAll(cs);row.unnumbered|=cs.isEmpty();row.recipes.add(r.id);
            }
        }
        var levels=new ArrayList<List<Row>>(TIERS);
        for(int i=0;i<TIERS;i++)levels.add(new ArrayList<>());
        for(var entry:routes.entrySet()){
            var k=entry.getKey();var r=entry.getValue();
            if(firstTier.get(k.product())!=k.tier())continue;
            levels.get(k.tier()-1).add(new Row(k.recipeType(),k.product(),List.copyOf(r.circuits),
                    r.unnumbered,Set.copyOf(r.recipes)));
        }
        Comparator<Row> order=Comparator.comparing((Row r)->r.recipeType().toString())
                .thenComparingInt(r->r.circuits().isEmpty()?-1:r.circuits().get(0))
                .thenComparing(r->r.product().fluid())
                .thenComparing(r->r.product().id().toString());
        return new Snapshot(levels.stream().map(rows->{rows.sort(order);return List.copyOf(rows);}).toList(),counted.size());
    }
    private DroneFirstProducts(){}
}

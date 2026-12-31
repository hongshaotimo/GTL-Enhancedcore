package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gtl.enhancedcore.common.machine.WorldFragmentCollectorMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gtladd.gtladditions.common.recipe.GTLAddRecipesTypes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;
import org.gtlcore.gtlcore.api.recipe.RecipeRunnerHelper;
import org.gtlcore.gtlcore.api.machine.trait.ILockRecipe;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;

/** Collapse circuit variants without mixing recipes that require different fragments, drills or materials. */
public final class WorldFragmentRecipes {
    private WorldFragmentRecipes() {}

    private static final ResourceLocation CIRCUIT = new ResourceLocation("gtceu", "programmed_circuit");
    private static final ResourceLocation LARGE_COLLECTOR = new ResourceLocation("gtceu", "large_fragment_world_collection_machine");
    private record Index(Map<GTRecipeType, List<GTRecipe>> types, LargeFragmentDrillRoutes drills) {}
    private static volatile Index index = new Index(Map.of(), LargeFragmentDrillRoutes.index(List.of()));

    public static boolean isFragmentType(GTRecipeType type) {
        return type == GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION || type == GTLAddRecipesTypes.INSTANCE.getSTAR_CORE_STRIPPER();
    }

    public static List<GTRecipe> routes(GTRecipeType type) { return index.types.getOrDefault(type, List.of()); }

    public static boolean collector(IRecipeCapabilityHolder holder) {
        return holder instanceof WorldFragmentCollectorMachine ||
                holder instanceof WorkableElectricMultiblockMachine machine && LARGE_COLLECTOR.equals(machine.getDefinition().getId());
    }

    private static boolean locked(IRecipeLogicMachine machine) {
        var lock = (ILockRecipe) machine.getRecipeLogic();
        return lock.isLock() && lock.getLockRecipe() != null;
    }

    public static boolean yieldLargePlain(IRecipeCapabilityHolder holder, GTRecipe recipe) {
        if (recipe == null || recipe.recipeType != GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION || !collector(holder)) return false;
        var choices = index.drills.alternatives().get(recipe.id);
        if (choices == null) return false;
        var machine = (IRecipeLogicMachine) holder;
        if (locked(machine)) return false;
        // Test each complete route against the real handlers. A partial order or a full
        // output hatch must not suppress the only recipe the machine can still run.
        for (var drill : choices) {
            if (RecipeRunnerHelper.matchRecipeInputNocache(holder, drill)
                    && drill.checkConditions(machine.getRecipeLogic()).isSuccess()
                    && drill.matchTickRecipe(holder).isSuccess()
                    && RecipeRunnerHelper.matchRecipeOutput(holder, drill)) return true;
        }
        return false;
    }

    public static void prioritizeDrills(IRecipeCapabilityHolder holder, List<GTRecipe> recipes) {
        if (!collector(holder) || locked((IRecipeLogicMachine) holder)) return;
        var drills = index.drills;
        if (recipes.stream().noneMatch(r -> drills.drilling().contains(r.id))) return;
        // Stable order keeps all other recipe types and explicit pattern choices intact.
        recipes.sort(Comparator.comparingInt(recipe -> drills.alternatives().containsKey(recipe.id) ? 1 : 0));
    }

    public static Predicate<GTRecipe> matching(IRecipeCapabilityHolder holder) {
        if (collector(holder)) return recipe -> RecipeRunnerHelper.matchRecipeInputNocache(holder, recipe);
        return recipe -> recipe.matchRecipeContents(IO.IN, holder, recipe.inputs, false).isSuccess();
    }

    private static int searchInputs(GTRecipe recipe) {
        return recipe.inputs.entrySet().stream().filter(entry -> entry.getKey().isRecipeSearchFilter())
                .mapToInt(entry -> entry.getValue().size()).sum();
    }

    private record Route(JsonObject inputs, JsonObject tickInputs, CompoundTag data,
                         List<RecipeCondition> conditions, List<?> ingredientActions) {}
    private record Variant(GTRecipe recipe, Map<RecipeCapability<?>, List<Content>> inputs) {}
    private record ItemKey(Item item, CompoundTag tag) {}
    private record FluidKey(Fluid fluid, CompoundTag tag) {}
    private record Drop(Content content, long amount) {
        private static Drop largest(Drop first, Drop next) {
            if (next.amount != first.amount) return next.amount > first.amount ? next : first;
            long firstChance = (long) first.content.chance * next.content.maxChance;
            long nextChance = (long) next.content.chance * first.content.maxChance;
            return nextChance > firstChance ? next : first;
        }
    }

    public static void merge(Map<ResourceLocation, Recipe<?>> recipes) {
        var sources = recipes.values().stream().filter(GTRecipe.class::isInstance).map(GTRecipe.class::cast)
                .filter(recipe -> isFragmentType(recipe.recipeType))
                .collect(Collectors.groupingBy(recipe -> recipe.recipeType));
        Map<GTRecipeType, List<GTRecipe>> merged = new IdentityHashMap<>();
        sources.forEach((type, variants) -> merged.put(type, mergeType(type, variants, recipes)));
        index = new Index(Map.copyOf(merged), LargeFragmentDrillRoutes.index(
                merged.getOrDefault(GTLRecipeTypes.FRAGMENT_WORLD_COLLECTION, List.of())));
    }

    private static List<GTRecipe> mergeType(GTRecipeType type, List<GTRecipe> sources, Map<ResourceLocation, Recipe<?>> recipes) {
        Map<Route, List<Variant>> routes = new LinkedHashMap<>();
        var serializer = new GTRecipeBuilder(type.registryName, type);
        sources.sort(Comparator.comparing(GTRecipe::getId));
        for (var recipe : sources) {
            var inputs = new IdentityHashMap<>(recipe.inputs);
            var items = recipe.getInputContents(ItemRecipeCapability.CAP).stream()
                    .filter(content -> !isCircuit(content)).toList();
            if (items.isEmpty()) inputs.remove(ItemRecipeCapability.CAP);
            else inputs.put(ItemRecipeCapability.CAP, items);
            var route = new Route(serializer.capabilitiesToJson(inputs), serializer.capabilitiesToJson(recipe.tickInputs),
                    recipe.data, recipe.conditions, recipe.ingredientActions);
            routes.computeIfAbsent(route, ignored -> new ArrayList<>()).add(new Variant(recipe, inputs));
            recipes.remove(recipe.getId());
        }
        var merged = new ArrayList<GTRecipe>(routes.size());
        for (var route : routes.values()) {
            var first = route.getFirst();
            var template = first.recipe;
            int duration = template.duration;
            Map<ItemKey, Drop> items = new LinkedHashMap<>();
            Map<FluidKey, Drop> fluids = new LinkedHashMap<>();
            for (var entry : route) {
                var variant = entry.recipe;
                duration = Math.max(duration, variant.duration);
                for (var content : variant.getOutputContents(ItemRecipeCapability.CAP)) {
                    var ingredient = ItemRecipeCapability.CAP.of(content.content);
                    var stacks = ingredient.getItems();
                    if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                    var stack = stacks[0];
                    long amount = ingredient instanceof LongIngredient large ? large.getActualAmount() : stack.getCount();
                    items.merge(new ItemKey(stack.getItem(), stack.getTag()), new Drop(content, amount), Drop::largest);
                }
                for (var content : variant.getOutputContents(FluidRecipeCapability.CAP)) {
                    var ingredient = FluidRecipeCapability.CAP.of(content.content);
                    var stacks = ingredient.getStacks();
                    if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                    var stack = stacks[0];
                    fluids.merge(new FluidKey(stack.getFluid(), stack.getTag()), new Drop(content, ingredient.getAmount()), Drop::largest);
                }
            }
            var outputs = new IdentityHashMap<>(template.outputs);
            if (!items.isEmpty()) outputs.put(ItemRecipeCapability.CAP, items.values().stream().map(Drop::content).toList());
            if (!fluids.isEmpty()) outputs.put(FluidRecipeCapability.CAP, fluids.values().stream().map(Drop::content).toList());
            var recipe = new GTRecipe(template.recipeType, template.getId(), first.inputs, outputs,
                    template.tickInputs, template.tickOutputs, template.inputChanceLogics, template.outputChanceLogics,
                    template.tickInputChanceLogics, template.tickOutputChanceLogics, template.conditions,
                    template.ingredientActions, template.data, duration, template.isFuel());
            recipes.put(recipe.getId(), recipe);
            merged.add(recipe);
        }
        // Prefer the rocket/drill route when a simpler recipe is also satisfied.
        merged.sort(Comparator.comparingInt(WorldFragmentRecipes::searchInputs).reversed().thenComparing(GTRecipe::getId));
        return List.copyOf(merged);
    }

    private static boolean isCircuit(Content content) {
        var ingredient = ItemRecipeCapability.CAP.of(content.content);
        if ((ingredient instanceof SizedIngredient sized ? sized.getInner() : ingredient) instanceof IntCircuitIngredient) return true;
        var stacks = ingredient.getItems();
        if (stacks.length == 0) return false;
        var circuit = ForgeRegistries.ITEMS.getValue(CIRCUIT);
        for (var stack : stacks) if (!stack.is(circuit)) return false;
        return true;
    }
}

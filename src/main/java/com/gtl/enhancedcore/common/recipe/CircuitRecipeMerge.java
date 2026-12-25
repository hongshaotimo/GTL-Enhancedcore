package com.gtl.enhancedcore.common.recipe;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import org.gtlcore.gtlcore.api.recipe.ingredient.LongIngredient;

/** Run once on all expanded GT recipes, before lookup construction. No mutations of source ingredients. */
public final class CircuitRecipeMerge {
    private static final ResourceLocation EXTRUDER = new ResourceLocation("gtceu", "extruder");
    private static final ResourceLocation WIREMILL = new ResourceLocation("gtceu", "wiremill");
    private final CircuitMaterials materials = new CircuitMaterials();
    private final Map<ResourceLocation, Recipe<?>> recipes;
    private final Set<ResourceLocation> removed = new HashSet<>();
    private final Map<ResourceLocation, GTRecipe> changed = new HashMap<>();
    private int moved, duplicates, reassigned;

    private CircuitRecipeMerge(Map<ResourceLocation, Recipe<?>> recipes) { this.recipes = recipes; }

    public static void apply(Map<ResourceLocation, Recipe<?>> recipes) {
        var merge = new CircuitRecipeMerge(recipes);
        merge.run();
        // Compare the final circuit assignments and this reload's tag bindings before GT builds its lookup.
        RedundantRecipes.remove(recipes, merge.materials);
    }

    private record Row(ResourceLocation id, GTRecipe recipe, boolean affected, int wire) {
        boolean explicit() {
            return id.getNamespace().equals("lens_module") || id.getNamespace().equals("mold_module");
        }
        long power() {
            long sum = 0;
            for (var entry : recipe.tickInputs.entrySet()) if (entry.getKey().name.equals("eu")) {
                for (var c : entry.getValue()) if (c.content instanceof Number n) sum += n.longValue();
            }
            return sum;
        }
    }

    // A generated route may inherit the source namespace. Match the hand-authored ID layout first.
    private static int priority(Row row) {
        if (!row.explicit()) return 2;
        String path = row.id.getPath();
        int slash = path.indexOf('/');
        if (slash < 0) return 1;
        String name = path.substring(slash + 1);
        if (row.id.getNamespace().equals("mold_module")) return name.contains("/") ? 1 : 0;
        int next = name.indexOf('/');
        if (next < 0 || name.indexOf('/', next + 1) >= 0) return 1;
        return switch (name.substring(0, next)) {
            case "focus", "laser", "precision", "nano", "photon", "lens_replace" -> 0;
            default -> 1;
        };
    }

    private static final Comparator<Row> ORDER = Comparator.comparingInt(CircuitRecipeMerge::priority)
            .thenComparingInt(r -> r.recipe.duration).thenComparingLong(Row::power).thenComparing(r -> r.id.toString());

    private void run() {
        // Collect type membership once. Only materialize full keys for types with controls to convert.
        Map<GTRecipeType, List<Row>> types = new IdentityHashMap<>();
        Set<GTRecipeType> affected = new HashSet<>();
        List<Row> wires = new ArrayList<>();
        recipes.forEach((id, value) -> {
            if (!(value instanceof GTRecipe recipe)) return;
            boolean extruder = EXTRUDER.equals(recipe.recipeType.registryName);
            boolean tool = false;
            for (var c : recipe.getInputContents(ItemRecipeCapability.CAP)) {
                if (c.chance == 0 && materials.item(c).tool() > 0) { tool = true; break; }
            }
            int wire = -1;
            boolean producesTool = false;
            if (tool || extruder) for (var c : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
                var output = materials.item(c);
                producesTool |= output.producesTool();
                wire = Math.max(wire, output.wire());
            }
            var row = new Row(id, recipe, tool && !producesTool, extruder ? wire : -1);
            if (row.wire > 0) { wires.add(row); return; }
            types.computeIfAbsent(recipe.recipeType, k -> new ArrayList<>()).add(row);
            if (row.affected || row.explicit()) affected.add(recipe.recipeType);
        });
        if (!wires.isEmpty()) {
            var mill = (GTRecipeType) BuiltInRegistries.RECIPE_TYPE.getOptional(WIREMILL).orElseThrow();
            var routes = types.computeIfAbsent(mill, k -> new ArrayList<>());
            Set<Object> rolled = new HashSet<>();
            for (var row : routes) rolled.add(wireKey(row.recipe));
            for (var row : wires) {
                removed.add(row.id);
                if (rolled.contains(wireKey(row.recipe))) { duplicates++; continue; }
                var id = new ResourceLocation("circuit_tools", "wiremill/" + row.id.toString().replace(':', '_').replace('/', '_'));
                var recipe = copy(row.recipe, mill, id, row.recipe.inputs);
                if (recipes.containsKey(id) || changed.putIfAbsent(id, recipe) != null) {
                    throw new IllegalStateException("Wire recipe ID collision: " + id);
                }
                routes.add(new Row(id, recipe, true, row.wire));
                moved++;
            }
            affected.add(mill);
        }
        for (var type : affected) convert(types.get(type));
        // Commit only after all types have a valid assignment.
        for (var id : removed) recipes.remove(id);
        recipes.putAll(changed);
        LogUtils.getLogger().info("GT recipe merge: {} changed, {} duplicates, {} wire moves, {} circuit changes",
                changed.size(), duplicates, moved, reassigned);
    }

    private void convert(List<Row> rows) {
        Map<Object, List<Row>> groups = new HashMap<>();
        for (var row : rows) {
            var key = List.of(wireKey(row.recipe), bag(row.recipe.tickOutputs, Mode.ALL));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        List<Row> controls = new ArrayList<>();
        var occupied = new CircuitSlots();
        for (var group : groups.values()) {
            if (group.stream().noneMatch(r -> r.affected || r.explicit())) {
                for (var row : group) for (var c : row.recipe.getInputContents(ItemRecipeCapability.CAP)) {
                    if (c.chance != 0) continue;
                    int circuit = materials.item(c).circuit();
                    if (circuit >= 0) occupied.reserve(circuit, search(row.recipe));
                }
                continue;
            }
            group.sort(ORDER);
            boolean override = group.get(0).explicit();
            Set<Object> seen = new HashSet<>();
            for (var row : group) {
                boolean keep = override ? row == group.get(0) : group.size() == 1 || seen.add(semantic(row.recipe));
                if (keep) {
                    controls.add(row);
                } else {
                    removed.add(row.id);
                    changed.remove(row.id);
                    duplicates++;
                }
            }
        }
        controls.sort(ORDER);
        for (var row : controls) {
            var recipe = row.recipe;
            var items = new ArrayList<Content>();
            int circuit = -1, tool = -1;
            for (var c : recipe.getInputContents(ItemRecipeCapability.CAP)) {
                if (c.chance == 0) {
                    var key = materials.item(c);
                    if (key.tool() > 0) { if (tool < 0) tool = key.tool(); continue; }
                    if (key.circuit() >= 0) { if (circuit < 0) circuit = key.circuit(); continue; }
                }
                items.add(c);
            }
            int preferred = row.wire > 0 ? row.wire : circuit >= 0 ? circuit : tool;
            if (preferred < 0) continue;
            var keys = search(recipe);
            int config = occupied.choose(preferred, keys, row.id);
            if (config != preferred) reassigned++;
            items.add(new Content(SizedIngredient.create(IntCircuitIngredient.circuitInput(config), 1),
                    0, 10000, 0, null, null));
            var inputs = new IdentityHashMap<>(recipe.inputs);
            inputs.put(ItemRecipeCapability.CAP, items);
            changed.put(row.id, copy(recipe, recipe.recipeType, row.id, inputs));
        }
    }

    private Object wireKey(GTRecipe r) { return List.of(bag(r.inputs, Mode.CONSUMED), bag(r.outputs, Mode.ALL)); }

    private Object semantic(GTRecipe r) {
        var data = r.data.copy();
        data.remove("euTier");
        var conditions = r.conditions.stream().map(c -> List.of(c.getType(), c.isReverse(), c.serialize())).toList();
        return Arrays.asList(bag(r.inputs, Mode.CATALYST), bag(r.tickInputs, Mode.NO_EU), conditions, data,
                r.inputChanceLogics, r.outputChanceLogics, r.tickInputChanceLogics, r.tickOutputChanceLogics,
                r.ingredientActions, r.isFuel());
    }

    private enum Mode { ALL, CONSUMED, CATALYST, NO_EU }
    private record Part(RecipeCapability<?> capability, Object key, long amount, int chance, int max,
            int boost, String slot, String ui) {}

    private Map<Part, Integer> bag(Map<RecipeCapability<?>, List<Content>> map, Mode mode) {
        Map<Part, Integer> bag = new HashMap<>();
        map.forEach((cap, entries) -> {
            if (mode == Mode.NO_EU && cap.name.equals("eu")) return;
            for (var c : entries) {
                if (mode == Mode.CONSUMED && c.chance == 0 || mode == Mode.CATALYST && c.chance != 0) continue;
                Object key;
                long amount = 1;
                if (cap == ItemRecipeCapability.CAP) {
                    var item = materials.item(c);
                    if (mode == Mode.CATALYST && (item.tool() > 0 || item.circuit() >= 0)) continue;
                    key = item.material();
                    if (c.content instanceof LongIngredient large) amount = large.getActualAmount();
                    else if (c.content instanceof SizedIngredient sized) amount = sized.getAmount();
                } else if (cap == FluidRecipeCapability.CAP && c.content instanceof FluidIngredient fluid) {
                    key = materials.fluid(fluid);
                    amount = fluid.getAmount();
                } else key = cap.serializer.toJsonContent(c);
                bag.merge(new Part(cap, key, amount, c.chance, c.maxChance, c.tierChanceBoost,
                        c.slotName, c.uiName), 1, Integer::sum);
            }
        });
        return bag;
    }

    private record Material(boolean fluid, Object value) {}
    private Set<Material> search(GTRecipe recipe) {
        Set<Material> keys = new HashSet<>();
        for (var c : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            var item = materials.item(c);
            if (c.chance == 0 && (item.tool() > 0 || item.circuit() >= 0)) continue;
            keys.add(new Material(false, item.material()));
        }
        for (var c : recipe.getInputContents(FluidRecipeCapability.CAP)) {
            var fluid = FluidRecipeCapability.CAP.of(c.content);
            keys.add(new Material(true, materials.fluid(fluid).material()));
        }
        return keys;
    }

    // For two nonempty comparable sets at least one material is shared. Probe only its postings.
    private static final class CircuitSlots {
        private final Map<Material, List<Reservation>> index = new HashMap<>();
        private long used, empty;
        private record Reservation(long bit, Set<Material> keys) {}

        void reserve(int config, Set<Material> keys) {
            if (config < 0 || config > 32) throw new IllegalArgumentException("Invalid circuit " + config);
            var reservation = new Reservation(1L << config, keys);
            used |= reservation.bit;
            if (keys.isEmpty()) empty |= reservation.bit;
            for (var key : keys) index.computeIfAbsent(key, k -> new ArrayList<>()).add(reservation);
        }

        int choose(int preferred, Set<Material> keys, ResourceLocation id) {
            long blocked = keys.isEmpty() ? used : empty;
            for (var key : keys) for (var other : index.getOrDefault(key, List.of())) {
                if ((blocked & other.bit) != 0) continue;
                if (keys.containsAll(other.keys) || other.keys.containsAll(keys)) blocked |= other.bit;
            }
            int config = preferred;
            if (config > 32 || (blocked & (1L << config)) != 0) {
                config = Long.numberOfTrailingZeros(~blocked & 0x1fffffffeL);
                if (config > 32) throw new IllegalStateException("No free circuit (1..32) for " + id);
            }
            reserve(config, keys);
            return config;
        }
    }

    private static GTRecipe copy(GTRecipe r, GTRecipeType type, ResourceLocation id,
            Map<RecipeCapability<?>, List<Content>> inputs) {
        return new GTRecipe(type, id, inputs, r.outputs, r.tickInputs, r.tickOutputs,
                r.inputChanceLogics, r.outputChanceLogics, r.tickInputChanceLogics, r.tickOutputChanceLogics,
                r.conditions, r.ingredientActions, r.data, r.duration, r.isFuel());
    }
}

package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;

/** Retarget material recipes without changing their IDs, amounts, machine type or research keys. */
public final class GridEnergyHatchRecipes {
    private static final ResourceLocation MAX_4A_DYNAMO_RECIPE = new ResourceLocation(
            GridEnergyHatches.GRID_MOD, "assembler/net_energy_output_hatch_max_4a");

    private GridEnergyHatchRecipes() {}

    public static Map<ResourceLocation, JsonElement> rewritePack(Map<ResourceLocation, JsonElement> recipes) {
        if (!GridEnergyHatches.enabled()) return recipes;
        var result = new LinkedHashMap<ResourceLocation, JsonElement>();
        recipes.forEach((id, raw) -> {
            JsonElement rewritten = raw.isJsonObject() ? rewrite(id, raw.getAsJsonObject()) : raw;
            if (rewritten != null) result.put(id, rewritten);
        });
        return result;
    }

    /** Same object = unchanged; null = retired wireless production or old same-spec conversion. */
    public static JsonObject rewrite(ResourceLocation id, JsonObject recipe) {
        if (!GridEnergyHatches.enabled()) return recipe;
        if (obsolete(recipe)) return null;
        if (MAX_4A_DYNAMO_RECIPE.equals(id)) {
            // fix9's native alternate MAX 4A recipe actually takes and produces 16A hatches.
            return replace(recipe, id, true).getAsJsonObject();
        }
        return replace(recipe, id, false).getAsJsonObject();
    }

    public static Recipe<?> read(ResourceLocation id, JsonObject recipe) {
        var type = new ResourceLocation(GsonHelper.getAsString(recipe, "type"));
        var serializer = BuiltInRegistries.RECIPE_SERIALIZER.getOptional(type)
                .orElseThrow(() -> new IllegalStateException("Unknown recipe serializer " + type + " for " + id));
        return serializer.fromJson(id, recipe);
    }

    private static boolean obsolete(JsonObject recipe) {
        for (String field : new String[]{"result", "results", "output", "outputs", "tickOutputs"}) {
            var output = recipe.get(field);
            if (output == null) continue;
            if (anyId(output, name -> (name.startsWith("gtmthings:")
                    || name.startsWith(GridEnergyHatches.GRID_MOD + ":") && name.contains("a_wireless_laser_"))
                    && GridEnergyHatches.replacement(name) != null)) return true;
            if (anyId(output, name -> name.startsWith(GridEnergyHatches.GRID_MOD + ":")
                    && (name.contains("a_net_energy_") || name.contains("a_net_laser_"))
                    && anyId(recipe, input -> {
                        var replacement = GridEnergyHatches.replacement(input);
                        return replacement != null && name.equals(replacement.toString());
                    }))) return true;
        }
        return false;
    }

    private static boolean anyId(JsonElement value, Predicate<String> test) {
        if (value instanceof JsonPrimitive primitive) return primitive.isString() && test.test(primitive.getAsString());
        if (value instanceof JsonObject object) {
            for (var entry : object.entrySet()) if (anyId(entry.getValue(), test)) return true;
        } else if (value instanceof JsonArray array) {
            for (var element : array) if (anyId(element, test)) return true;
        }
        return false;
    }

    /** Copy only paths containing affected values; don't mutate a JSON tree owned by another loader. */
    private static JsonElement replace(JsonElement value, ResourceLocation recipeId, boolean fixMaxDynamo) {
        if (value instanceof JsonPrimitive primitive && primitive.isString()) {
            String old = primitive.getAsString();
            var replacement = GridEnergyHatches.replacement(old);
            if (fixMaxDynamo && (old.equals("gtmadvancedhatch:opv_16a_net_energy_output_hatch")
                    || old.equals("gtmadvancedhatch:max_16a_net_energy_output_hatch"))) {
                replacement = new ResourceLocation(old.replace("_16a_", "_4a_"));
            }
            if (replacement == null) return value;
            if (!ForgeRegistries.ITEMS.containsKey(replacement)) {
                throw new IllegalStateException("Missing grid energy hatch " + replacement + " for " + old + " in " + recipeId);
            }
            return new JsonPrimitive(replacement.toString());
        }
        if (value instanceof JsonObject object) {
            JsonObject changed = null;
            for (var entry : object.entrySet()) {
                var replacement = replace(entry.getValue(), recipeId, fixMaxDynamo);
                if (replacement != entry.getValue()) {
                    if (changed == null) {
                        changed = new JsonObject();
                        for (var original : object.entrySet()) changed.add(original.getKey(), original.getValue());
                    }
                    changed.add(entry.getKey(), replacement);
                }
            }
            return changed == null ? value : changed;
        }
        if (value instanceof JsonArray array) {
            JsonArray changed = null;
            for (int index = 0; index < array.size(); index++) {
                var old = array.get(index);
                var replacement = replace(old, recipeId, fixMaxDynamo);
                if (changed == null && replacement != old) {
                    changed = new JsonArray(array.size());
                    for (int previous = 0; previous < index; previous++) changed.add(array.get(previous));
                }
                if (changed != null) changed.add(replacement);
            }
            return changed == null ? value : changed;
        }
        return value;
    }
}

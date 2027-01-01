// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public final class EquipmentRecipeCatalog {
    public static final List<String> TIERS = List.of("ulv", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv", "uhv", "uev", "uiv", "uxv", "opv", "max");
    public static final Set<String> CREATIVE_MODE_ONLY_OUTPUTS = Set.of("creative_computation_receiver_hatch", "plot_world_controller", "astral_wings");
    public static final Set<String> CAMPUS_PRESET_ONLY_OUTPUTS = Set.of("virtual_marker", "central_teleporter");
    private static final int MAX_INGREDIENT_COUNT = 1000000;

    private EquipmentRecipeCatalog() {
    }

    public static boolean requiresEquipmentRecipe(String var0) {
        return !CREATIVE_MODE_ONLY_OUTPUTS.contains(var0)
            && !CAMPUS_PRESET_ONLY_OUTPUTS.contains(var0)
            && !var0.equals("nano_forge_series")
            && !var0.equals("fusion_reactor_series")
            && !var0.equals("compressed_fusion_reactor_series")
            && !var0.matches("fusion_(?:ordinary|compressed)_core_(?:luv|zpm|uv|uhv|uev)");
    }

    public static List<EquipmentRecipeCatalog.Recipe> read(Reader reader) {
        JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
        if (root.get("schema").getAsInt() != 1) {
            throw new IllegalArgumentException("Unsupported equipment recipe schema");
        } else {
            List<EquipmentRecipeCatalog.Recipe> recipes = new ArrayList<>();
            Set<String> outputs = new HashSet<>();

            for (JsonElement element : root.getAsJsonArray("recipes")) {
                JsonObject json = element.getAsJsonObject();
                String output = json.get("output").getAsString();
                if (!output.matches("[a-z0-9_]+") || !outputs.add(output)) {
                    throw new IllegalArgumentException("Invalid/duplicate output " + output);
                }

                int tier = TIERS.indexOf(json.get("tier").getAsString());
                if (tier < 0) {
                    throw new IllegalArgumentException("Invalid tier for " + output);
                }

                String method = json.get("method").getAsString();
                List<EquipmentRecipeCatalog.Ingredient> items = new ArrayList<>();
                List<EquipmentRecipeCatalog.Fluid> fluids = new ArrayList<>();
                List<String> pattern = new ArrayList<>();
                Map<Character, EquipmentRecipeCatalog.Ingredient> key = new LinkedHashMap<>();
                int duration = 0;
                if (method.equals("crafting")) {
                    json.getAsJsonArray("pattern").forEach(row -> pattern.add(row.getAsString()));
                    if (pattern.size() != 3 || pattern.stream().anyMatch(row -> row.length() != 3)) {
                        throw new IllegalArgumentException("Invalid shaped pattern " + output);
                    }

                    json.getAsJsonObject("key").entrySet().forEach(entry -> {
                        if (((String)entry.getKey()).length() == 1 && !((String)entry.getKey()).equals(" ")) {
                            EquipmentRecipeCatalog.Ingredient value = ingredient(((JsonElement)entry.getValue()).getAsJsonObject(), false);
                            if (value.count != 1) {
                                throw new IllegalArgumentException("Crafting key count must be one");
                            } else {
                                key.put(((String)entry.getKey()).charAt(0), value);
                            }
                        } else {
                            throw new IllegalArgumentException("Invalid pattern key");
                        }
                    });
                    Set<Character> used = new HashSet<>();
                    pattern.forEach(row -> row.chars().filter(c -> c != 32).forEach(c -> used.add((char)c)));
                    if (!used.equals(key.keySet())) {
                        throw new IllegalArgumentException("Pattern/key mismatch " + output);
                    }
                } else {
                    int maxItems = switch (method) {
                        case "assembler" -> 9;
                        case "assembly_line" -> 16;
                        default -> throw new IllegalArgumentException("Unknown recipe method " + method);
                    };
                    duration = json.get("duration").getAsInt();
                    json.getAsJsonArray("ingredients").forEach(value -> items.add(ingredient(value.getAsJsonObject(), true)));
                    if (duration <= 0 || items.isEmpty() || items.size() > maxItems) {
                        throw new IllegalArgumentException("Invalid machine recipe " + output);
                    }

                    json.getAsJsonArray("fluids").forEach(value -> {
                        JsonObject fluid = value.getAsJsonObject();
                        String id = fluid.get("fluid").getAsString();
                        int amount = fluid.get("amount").getAsInt();
                        if (validId(id) && amount > 0) {
                            fluids.add(new EquipmentRecipeCatalog.Fluid(id, amount));
                        } else {
                            throw new IllegalArgumentException("Invalid fluid " + id);
                        }
                    });
                    if (fluids.size() > (method.equals("assembler") ? 1 : 4)) {
                        throw new IllegalArgumentException("Too many fluids " + output);
                    }

                    if (method.equals("assembly_line") && tier < 6) {
                        throw new IllegalArgumentException("Assembly line is LuV+ " + output);
                    }
                }

                recipes.add(
                    new EquipmentRecipeCatalog.Recipe(
                        output, tier, method, duration, List.copyOf(items), List.copyOf(fluids), List.copyOf(pattern), Map.copyOf(key)
                    )
                );
            }

            return List.copyOf(recipes);
        }
    }

    private static EquipmentRecipeCatalog.Ingredient ingredient(JsonObject json, boolean allowFallback) {
        boolean tag = json.has("tag");
        if (tag == json.has("item")) {
            throw new IllegalArgumentException("Expected one item or tag");
        } else {
            String id = json.get(tag ? "tag" : "item").getAsString();
            int count = json.get("count").getAsInt();
            if (!validId(id) || count < 1 || count > 1000000) {
                throw new IllegalArgumentException("Invalid ingredient " + id);
            } else if (!json.has("fallback")) {
                return new EquipmentRecipeCatalog.Ingredient(id, tag, count);
            } else if (allowFallback && !tag) {
                EquipmentRecipeCatalog.Ingredient fallback = ingredient(json.getAsJsonObject("fallback"), false);
                if (!fallback.tag && !fallback.id.equals(id)) {
                    return new EquipmentRecipeCatalog.Ingredient(id, false, count, fallback);
                } else {
                    throw new IllegalArgumentException("Invalid item fallback for " + id);
                }
            } else {
                throw new IllegalArgumentException("Fallback requires a machine recipe item");
            }
        }
    }

    private static boolean validId(String id) {
        return id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
    }

    public record Fluid(String id, int amount) {
    }

    public record Ingredient(String id, boolean tag, int count, EquipmentRecipeCatalog.Ingredient fallback) {
        public Ingredient(String id, boolean tag, int count) {
            this(id, tag, count, null);
        }

        private EquipmentRecipeCatalog.Ingredient resolve(Predicate<String> hasItem) {
            return this.fallback != null && !hasItem.test(this.id) ? this.fallback : this;
        }
    }

    public record Recipe(
        String output,
        int tier,
        String method,
        int duration,
        List<EquipmentRecipeCatalog.Ingredient> ingredients,
        List<EquipmentRecipeCatalog.Fluid> fluids,
        List<String> pattern,
        Map<Character, EquipmentRecipeCatalog.Ingredient> key
    ) {
        public EquipmentRecipeCatalog.Recipe resolveIngredients(Predicate<String> hasItem) {
            List<EquipmentRecipeCatalog.Ingredient> resolved = this.ingredients.stream().map(ingredient -> ingredient.resolve(hasItem)).toList();
            return resolved.equals(this.ingredients)
                ? this
                : new EquipmentRecipeCatalog.Recipe(this.output, this.tier, this.method, this.duration, resolved, this.fluids, this.pattern, this.key);
        }
    }
}

package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** Only reviewed pairs may be folded. A missing or changed counterpart leaves both routes intact. */
final class RedundantRecipes {
    private static final Pattern BENDER = Pattern.compile("bender/bend_(.+)_plate_to_(double_plate|dense_plate|foil)");
    private final Map<ResourceLocation, Recipe<?>> recipes;

    private RedundantRecipes(Map<ResourceLocation, Recipe<?>> recipes) {
        this.recipes = recipes;
    }

    static void remove(Map<ResourceLocation, Recipe<?>> recipes, CircuitMaterials materials) {
        var pass = new RedundantRecipes(recipes);
        int start = recipes.size();
        pass.fluids();
        int fluids = recipes.size();
        pass.rubber();
        int rubber = recipes.size();
        pass.plates(materials);
        int plates = recipes.size();
        pass.crafting(materials);
        LogUtils.getLogger().info("Removed redundant recipes: {} fluids, {} rubber, {} bender, {} crafting duplicates",
                start - fluids, fluids - rubber, rubber - plates, plates - recipes.size());
    }

    private void fluids() {
        // These two generated cuts round to one tick. Ordinary water is unlimited in this pack.
        for (String metal : List.of("astraltitanium", "celestialtungsten")) {
            String cut = "cutter/cut_" + metal + "_block_to_plate";
            var water = fluid(tag("water"), 4);
            machine(cut + "_water", cut + "_distilled_water", new Swap(fluid(tag("distilled_water"), 3), water));
            machine(cut + "_water", cut, new Swap(fluid(tag("lubricant"), 1), water));
            for (int grade : List.of(8, 16)) {
                machine(cut + "_water", cut + "_" + grade + "_water",
                        new Swap(fluid(tag("grade_" + grade + "_purified_water"), 1), water));
            }
        }
        machine("cutter/cut_rubber_rod_to_bolt_8_water", "cutter/cut_rubber_rod_to_bolt_16_water",
                liquid("grade_16_purified_water", "grade_8_purified_water", 1));
        for (String material : List.of("paper_dust", "sugar_cane", "wood_dust")) {
            String paper = "chemical_bath/paper_from_" + material;
            machine(paper, paper + "_distilled", liquid("distilled_water", "water", 100));
        }
        machine("fluid_solidifier/snowball", "fluid_solidifier/snowball_distilled", liquid("distilled_water", "water", 250));
        machine("fluid_solidifier/snow_block", "fluid_solidifier/snow_block_distilled", liquid("distilled_water", "water", 1000));
        machine("electrolyzer/water_electrolysis", "electrolyzer/distilled_water_electrolysis",
                liquid("distilled_water", "water", 1000));
        machine("fluid_heater/heat_water_to_steam", "fluid_heater/heat_distilled_to_steam",
                liquid("distilled_water", "water", 6));
        machine("autoclave/raw_crystal_chip_from_part_bacterial_sludge", "autoclave/raw_crystal_chip_from_part_mutagen",
                liquid("mutagen", "bacterial_sludge", 250));
    }

    private void rubber() {
        for (String tier : List.of("lv", "mv", "hv", "ev")) {
            for (String rubber : List.of("silicone_rubber", "styrene_butadiene_rubber")) {
                String alt = rubber.equals("silicone_rubber") ? "sr" : "sbr";
                String pump = "electric_pump_" + tier + "_";
                String conveyor = "conveyor_module_" + tier + "_";
                String line = "component_assembly_line/" + tier + "_";
                var rings = new Swap(tag("rings/" + rubber), tag("rings/rubber"));
                machine("assembler/" + pump + "rubber", "assembler/" + pump + rubber, rings);
                machine("assembler/" + conveyor + "rubber", "assembler/" + conveyor + rubber, liquid(rubber, "rubber", 864));
                machine(line + "electric_pump_rubber", line + "electric_pump_" + alt,
                        new Swap(fluid(atom("fluid", "gtceu:" + rubber), 3456), fluid(atom("fluid", "gtceu:rubber"), 3456)));
                machine(line + "conveyor_module_rubber", line + "conveyor_module_" + alt,
                        new Swap(atom("item", "gtceu:" + rubber + "_plate"), atom("item", "gtceu:rubber_plate")));
                craft("gtceu:shaped/" + pump + "rubber", "gtceu:shaped/" + pump + rubber, rings);
                craft("gtceu:shaped/" + conveyor + "rubber", "gtceu:shaped/" + conveyor + rubber,
                        new Swap(tag("plates/" + rubber), tag("plates/rubber")));
            }
        }
    }

    private void plates(CircuitMaterials materials) {
        var candidates = new ArrayList<String>();
        for (var id : recipes.keySet()) {
            if (id.getNamespace().equals("gtceu") && id.getPath().startsWith("bender/bend_")) candidates.add(id.getPath());
        }
        for (String path : candidates) {
            var match = BENDER.matcher(path);
            if (!match.matches()) continue;
            String material = match.group(1), product = match.group(2);
            if (materials.itemTag("forge:ingots/" + material).isEmpty()) continue;
            String direct = "bender/bend_" + material + "_ingot_to_" + product;
            var ingot = new Swap(tag("plates/" + material), tag("ingots/" + material));
            if (product.equals("foil")) machine(direct, path, ingot, new Swap(circuit(1), circuit(10)));
            else machine(direct, path, ingot);
        }
    }

    private void crafting(CircuitMaterials materials) {
        for (String wood : List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "bamboo",
                "cherry", "mangrove", "crimson", "warped")) {
            craft("minecraft:" + wood + "_trapdoor", "gtceu:shaped/" + wood + "_trapdoor");
            String boat = wood + (wood.equals("bamboo") ? "_chest_raft" : "_chest_boat");
            craft("minecraft:" + boat, "gtceu:shapeless/" + boat);
        }
        craft("gtceu:shapeless/rubber_planks", "gtceu:shapeless/rubber_wood_planks");
        craft("gtlcore:shaped/fast_infinity_cell_0", "gtlcore:shaped/fast_infinity_cell_1");
        for (String metal : List.of("iron", "gold", "copper")) {
            String raw = "minecraft:raw_" + metal;
            String ore = "raw_materials/" + metal, block = "storage_blocks/raw_" + metal;
            // A second member would make the tagged recipe a genuine additional route.
            if (materials.itemTag("forge:" + ore).equals(Set.of(raw))) {
                craft(raw + "_block", "gtceu:shaped/compress_" + metal + "_to_ore_block",
                        new Swap(tag(ore), atom("item", raw)));
            }
            if (materials.itemTag("forge:" + block).equals(Set.of(raw + "_block"))) {
                craft(raw, "gtceu:shapeless/decompress_" + metal + "_from_ore_block",
                        new Swap(tag(block), atom("item", raw + "_block")));
            }
        }
    }

    private record Swap(JsonObject extra, JsonObject kept) {}

    private static JsonObject atom(String key, String value) {
        var result = new JsonObject();
        result.addProperty(key, value);
        return result;
    }

    private static JsonObject tag(String path) {
        return atom("tag", "forge:" + path);
    }

    private static JsonObject circuit(int config) {
        var result = atom("type", "gtceu:circuit");
        result.addProperty("configuration", config);
        return result;
    }

    private static JsonObject fluid(JsonObject selector, int amount) {
        var result = new JsonObject();
        var values = new JsonArray();
        values.add(selector);
        result.add("value", values);
        result.addProperty("amount", amount);
        return result;
    }

    private static Swap liquid(String extra, String kept, int amount) {
        return new Swap(fluid(tag(extra), amount), fluid(tag(kept), amount));
    }

    private void machine(String keep, String extra, Swap... swaps) {
        var id = new ResourceLocation("gtceu", extra);
        if (!(recipes.get(new ResourceLocation("gtceu", keep)) instanceof GTRecipe a)
                || !(recipes.get(id) instanceof GTRecipe b) || a.recipeType != b.recipeType
                || a.duration != b.duration || a.isFuel() || b.isFuel()
                || !Objects.equals(a.data, b.data) || !Objects.equals(a.ingredientActions, b.ingredientActions)
                || !a.inputChanceLogics.equals(b.inputChanceLogics) || !a.outputChanceLogics.equals(b.outputChanceLogics)
                || !a.tickInputChanceLogics.equals(b.tickInputChanceLogics)
                || !a.tickOutputChanceLogics.equals(b.tickOutputChanceLogics)
                || a.conditions.size() != b.conditions.size()) return;
        for (int i = 0; i < a.conditions.size(); i++) {
            var left = a.conditions.get(i);
            var right = b.conditions.get(i);
            if (left.getType() != right.getType() || left.isReverse() != right.isReverse()
                    || !left.serialize().equals(right.serialize())) return;
        }
        // Use detached capability JSON. Counts, chance/boost, NBT, circuit and slot names all participate.
        var builder = new GTRecipeBuilder(a.id, a.recipeType);
        var inputs = builder.capabilitiesToJson(b.inputs).deepCopy();
        for (var swap : swaps) {
            boolean found = false;
            for (var key : List.of("item", "fluid")) {
                if (!inputs.has(key)) continue;
                for (var part : inputs.getAsJsonArray(key)) {
                    var entry = part.getAsJsonObject();
                    var value = entry.get("content");
                    if (swap.extra.equals(value)) {
                        entry.add("content", swap.kept);
                        found = true;
                    } else if (value instanceof JsonObject sized && swap.extra.equals(sized.get("ingredient"))) {
                        sized.add("ingredient", swap.kept);
                        found = true;
                    }
                }
            }
            if (!found) return;
        }
        if (inputs.equals(builder.capabilitiesToJson(a.inputs))
                && builder.capabilitiesToJson(a.outputs).equals(builder.capabilitiesToJson(b.outputs))
                && builder.capabilitiesToJson(a.tickInputs).equals(builder.capabilitiesToJson(b.tickInputs))
                && builder.capabilitiesToJson(a.tickOutputs).equals(builder.capabilitiesToJson(b.tickOutputs))) {
            recipes.remove(id);
        }
    }

    private void craft(String keep, String extra, Swap... swaps) {
        var id = new ResourceLocation(extra);
        var a = recipes.get(new ResourceLocation(keep));
        var b = recipes.get(id);
        if (a == null || b == null || a.getClass() != b.getClass()
                || a.getClass() != ShapedRecipe.class && a.getClass() != ShapelessRecipe.class
                || !ItemStack.matches(a.getResultItem(RegistryAccess.EMPTY), b.getResultItem(RegistryAccess.EMPTY))) return;
        var expected = a.getIngredients().stream().map(Ingredient::toJson).toList();
        List<JsonElement> parts = new ArrayList<>(b.getIngredients().stream().map(Ingredient::toJson).toList());
        if (expected.size() != parts.size()) return;
        for (var swap : swaps) {
            if (!Collections.replaceAll(parts, swap.extra, swap.kept)) return;
        }
        if (a instanceof ShapedRecipe left && b instanceof ShapedRecipe right) {
            int width = left.getWidth();
            if (width <= 0 || width != right.getWidth() || left.getHeight() != right.getHeight()
                    || width * left.getHeight() != parts.size()) return;
            if (!expected.equals(parts)) {
                // Vanilla shaped recipes already accept a horizontal mirror, but not rotation.
                for (int i = 0; i < parts.size(); i += width) Collections.reverse(parts.subList(i, i + width));
                if (!expected.equals(parts)) return;
            }
        } else {
            for (var part : expected) if (!parts.remove(part)) return;
        }
        recipes.remove(id);
    }
}

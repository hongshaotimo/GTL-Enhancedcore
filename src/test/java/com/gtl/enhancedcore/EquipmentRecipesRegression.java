package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.recipe.C2RecipeDelta;
import com.gtl.enhancedcore.common.recipe.EquipmentRecipeCatalog;
import com.gtl.enhancedcore.common.recipe.PlantResearchMigration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

public final class EquipmentRecipesRegression {
    public static int run() throws Exception {
        int checked = 0;
        var byOutput = new HashMap<String, EquipmentRecipeCatalog.Recipe>();
        try (var reader = Files.newBufferedReader(Path.of("src/main/resources/data/gtl_enhancedcore/equipment_recipes.json"))) {
            for (var recipe : EquipmentRecipeCatalog.read(reader)) byOutput.put(recipe.output(), recipe);
        }
        var baseline = JsonParser.parseString(Files.readString(Path.of("src/test/resources/registration-baseline.json"))).getAsJsonObject();
        Set<String> expected = new HashSet<>(Set.of("pattern_generator", "plot_world_controller", "astral_wings",
                "virtual_marker", "central_teleporter", "me_quest_relay"));
        for (String list : new String[]{"literal_machine_ids", "tiered_machine_ids"}) {
            baseline.getAsJsonArray(list).forEach(value -> expected.add(value.getAsString()));
        }
        baseline.getAsJsonArray("plus_factory_ids").forEach(value -> expected.add(value.getAsString()));
        baseline.getAsJsonArray("resonator_tiers").forEach(value -> expected.add(value.getAsString().toLowerCase(java.util.Locale.ROOT) + "_crystal_resonator"));
        baseline.getAsJsonArray("thread_hatch_tiers").forEach(value -> expected.add(value.getAsString().toLowerCase(java.util.Locale.ROOT) + "_thread_hatch"));
        baseline.getAsJsonArray("charger_tiers").forEach(value -> expected.add(value.getAsString().toLowerCase(java.util.Locale.ROOT) + "_wireless_charger"));
        require(expected.containsAll(EquipmentRecipeCatalog.CREATIVE_MODE_ONLY_OUTPUTS),
                "Creative-only equipment must be registered"); checked++;
        require(EquipmentRecipeCatalog.CAMPUS_PRESET_ONLY_OUTPUTS.equals(Set.of("virtual_marker", "central_teleporter")),
                "Only the two campus-exclusive devices are exempt from acquisition recipes"); checked++;
        require(expected.containsAll(EquipmentRecipeCatalog.CAMPUS_PRESET_ONLY_OUTPUTS),
                "Campus-exclusive equipment must be registered"); checked++;
        String campusDevices = Files.readString(Path.of(
                "src/main/java/com/gtl/enhancedcore/common/world/campus/CampusDeviceBlocks.java"));
        for (String output : EquipmentRecipeCatalog.CAMPUS_PRESET_ONLY_OUTPUTS) {
            require(campusDevices.contains(".block(\"" + output + "\","),
                    "Exempt campus equipment must have a real block registration: " + output); checked++;
            require(!EquipmentRecipeCatalog.requiresEquipmentRecipe(output) && !byOutput.containsKey(output),
                    "Preset-generated device must not require or define a recipe: " + output); checked++;
        }
        require(EquipmentRecipeCatalog.requiresEquipmentRecipe("pattern_generator")
                        && EquipmentRecipeCatalog.requiresEquipmentRecipe("unlisted_equipment"),
                "Ordinary and future equipment still require recipes"); checked++;
        // These registrations are outside the machine families listed in registration-baseline.json.
        var common = Path.of("src/main/java/com/gtl/enhancedcore/common");
        var items = Files.readString(common.resolve("data/GTLEnhancedcoreItems.java"));
        var builder = Files.readString(common.resolve("builder/BuilderRegistration.java"));
        var parts = Files.readString(common.resolve("registration/PartMachineRegistration.java"));
        var ore = Files.readString(common.resolve("machine/ore/OreWorks.java"));
        var production = Files.readString(common.resolve("production/Production.java"));
        for (String output : Set.of("multiblock_builder", "neutron_array_hatch", "assembly_manager",
                "portable_central_teleporter", "me_process_terminal", "me_ore_processing_center",
                "me_production_meter")) {
            boolean registered = switch (output) {
                case "multiblock_builder" -> builder.contains(".block(\"" + output + "\",");
                case "neutron_array_hatch" -> parts.contains(".machine(\"" + output + "\",");
                case "me_ore_processing_center" -> ore.contains("NAME = \"" + output + "\"")
                        && ore.contains(".multiblock(NAME,");
                case "me_production_meter" -> items.contains("com.gtl.enhancedcore.common.production.Production.init();")
                        && production.matches("(?s).*REGISTRATE\\.item\\(\"" + output
                                + "\",\\s*Production::new\\)[^;]*\\.register\\(\\);.*");
                default -> items.contains(".item(\"" + output + "\",");
            };
            require(registered && EquipmentRecipeCatalog.requiresEquipmentRecipe(output),
                    "Equipment must be registered and obtainable: " + output); checked++;
            expected.add(output);
        }
        expected.removeIf(output -> !EquipmentRecipeCatalog.requiresEquipmentRecipe(output));
        var missing = new java.util.TreeSet<>(expected);
        missing.removeAll(byOutput.keySet());
        var extra = new java.util.TreeSet<>(byOutput.keySet());
        extra.removeAll(expected);
        require(byOutput.keySet().equals(expected), "Every recipe-required registered item needs exactly one acquisition recipe"
                + " (missing=" + missing + ", extra=" + extra + ")"); checked++;
        var upgradedCircuits = java.util.Map.of(
                "stellar_confinement_fusion_reactor", "kubejs:cosmic_mainframe");
        for (var entry : upgradedCircuits.entrySet()) {
            var recipe = byOutput.get(entry.getKey());
            require(recipe.ingredients().stream().anyMatch(i -> i.id().equals(entry.getValue()) && i.count() == 16),
                    "Requested mainframe x16 required: " + entry.getKey()); checked++;
            require(recipe.ingredients().stream().noneMatch(i -> i.id().equals("gtceu:nano_processor_mainframe")
                            || i.id().equals("gtceu:wetware_processor_mainframe")),
                    "Old mainframe must not remain: " + entry.getKey()); checked++;
        }
        for (var recipe : byOutput.values()) {
            for (var ingredient : recipe.ingredients()) {
                if (ingredient.id().startsWith("gtl_enhancedcore:")) {
                    var prerequisite = byOutput.get(ingredient.id().substring("gtl_enhancedcore:".length()));
                    // 允许同阶段前置：MV 无线充能器的配方电压为 LV，其前置 lv_wireless_charger 同为 LV
                    //（2026-09-22 用户指定「配方电压改成 LV」）。真正的约束是不允许前置阶段高于本配方，
                    // 也不允许自引用，否则会出现阶段倒挂或循环依赖。
                    require(prerequisite != null && prerequisite != recipe && prerequisite.tier() <= recipe.tier(),
                            "No self/forward dependency for " + recipe.output()); checked++;
                }
            }
            if (recipe.output().equals("neutron_array_hatch")) {
                // Tier I consumes the factory itself. Its four specified parts replace the generic circuit cost.
                var partsRequired = Set.of(
                        new EquipmentRecipeCatalog.Ingredient("gtl_enhancedcore:neutron_control_factory", false, 1),
                        new EquipmentRecipeCatalog.Ingredient("gtceu:zpm_machine_hull", false, 1),
                        new EquipmentRecipeCatalog.Ingredient("gtceu:zpm_field_generator", false, 2),
                        new EquipmentRecipeCatalog.Ingredient("gtceu:zpm_emitter", false, 4));
                require(recipe.method().equals("assembler") && EquipmentRecipeCatalog.TIERS.get(recipe.tier()).equals("zpm")
                                && recipe.fluids().isEmpty() && recipe.ingredients().size() == partsRequired.size()
                                && Set.copyOf(recipe.ingredients()).equals(partsRequired),
                        "Tier I neutron array hatch requires the exact ZPM assembly bill"); checked++;
            } else if (!recipe.method().equals("crafting")) {
                require(recipe.ingredients().stream().anyMatch(ingredient -> ingredient.id().equals(
                        "gtceu:circuits/" + EquipmentRecipeCatalog.TIERS.get(recipe.tier()))), "Own-tier circuits required: " + recipe.output()); checked++;
            }
        }
        for (int tier = 4; tier <= 14; tier++) {
            var recipe = byOutput.get(EquipmentRecipeCatalog.TIERS.get(tier) + "_thread_hatch");
            require(recipe.tier() == tier && recipe.method().equals(tier < 6 ? "assembler" : "assembly_line"),
                    "Thread hatch voltage and production route"); checked++;
            if (tier > 4) {
                String prior = "gtl_enhancedcore:" + EquipmentRecipeCatalog.TIERS.get(tier - 1) + "_thread_hatch";
                require(recipe.ingredients().stream().anyMatch(i -> prior.equals(i.id()) && i.count() == 1),
                        "Thread hatch upgrade consumes the previous tier"); checked++;
            }
        }
        String previous = null;
        for (int tier = 1; tier <= 14; tier++) {
            String name = EquipmentRecipeCatalog.TIERS.get(tier) + "_crystal_resonator";
            var recipe = byOutput.get(name);
            require(recipe.tier() == tier, "Resonator processing voltage must match tier"); checked++;
            if (previous != null) {
                String prerequisite = "gtl_enhancedcore:" + previous;
                require(recipe.ingredients().stream().anyMatch(i -> i.id().equals(prerequisite) && i.count() == 1), "Resonator upgrade consumes previous tier"); checked++;
            }
            previous = name;
        }
        var original = JsonParser.parseString("""
                {"inputs":{"item":[{"content":{"item":"gtceu:processing_plant"}}]},
                 "outputs":{"item":[{"content":{"item":"gtceu:data_module","nbt":"1x_gtceu_processing_plant"}}]},
                 "duration":4096000,"tickInputs":{"eu":2013265920}}
                """);
        var migrated = PlantResearchMigration.migrate("gtceu:research_station/1_x_gtceu_processing_plant", original);
        require(!original.equals(migrated), "Research item migrated"); checked++;
        require(migrated.getAsJsonObject().get("inputs").toString().contains("gtl_enhancedcore:processing_plus"),
                "Research consumes the replacement factory"); checked++;
        require(original.toString().contains("\"item\":\"gtceu:processing_plant\""), "Original JSON untouched"); checked++;
        require(migrated.getAsJsonObject().get("outputs").equals(original.getAsJsonObject().get("outputs")), "Research output ID/NBT unchanged"); checked++;
        require(migrated.getAsJsonObject().get("duration").equals(original.getAsJsonObject().get("duration")), "Research cost unchanged"); checked++;
        require(PlantResearchMigration.migrate("gtceu:other", original) == original, "Other recipes untouched"); checked++;
        require(PlantResearchMigration.migrate("gtceu:research_station/1_x_gtceu_processing_plant", migrated).equals(migrated), "Migration is idempotent"); checked++;
        require(PlantResearchMigration.recipeIds().equals(Set.of(
                "gtceu:research_station/1_x_gtceu_processing_plant",
                "gtceu:research_station/1_x_gtceu_assemble_plant",
                "gtceu:research_station/1_x_gtceu_separated_plant",
                "gtceu:research_station/1_x_gtceu_mixed_plant")), "Targeted migration covers exactly four existing IDs"); checked++;
        for (String plant : Set.of("processing_plant", "assemble_plant", "separated_plant", "mixed_plant")) {
            var research = JsonParser.parseString("{\"inputs\":{\"item\":[{\"content\":{\"item\":\"gtceu:" + plant
                    + "\"}}]},\"outputs\":{\"research\":\"" + plant + "\"}}");
            var replacement = PlantResearchMigration.migrate("gtceu:research_station/1_x_gtceu_" + plant, research).getAsJsonObject();
            String expectedReplacement = switch (plant) {
                case "processing_plant" -> "processing_plus";
                case "assemble_plant" -> "assembling_plus";
                case "separated_plant" -> "separating_plus";
                case "mixed_plant" -> "mixing_plus";
                default -> throw new AssertionError("unknown plant " + plant);
            };
            require(replacement.get("inputs").toString().contains("gtl_enhancedcore:" + expectedReplacement),
                    "Every retired research input uses the combined factory"); checked++;
            require(replacement.get("outputs").equals(research.getAsJsonObject().get("outputs")),
                    "Existing research identity is retained"); checked++;
        }
        var recipes = new HashMap<String, com.google.gson.JsonElement>();
        recipes.put("gtceu:other", original);
        recipes.put("gtceu:research_station/1_x_gtceu_processing_plant", original);
        for (String id : PlantResearchMigration.recipeIds()) {
            recipes.computeIfPresent(id, PlantResearchMigration::migrate);
        }
        require(recipes.size() == 2 && recipes.get("gtceu:other") == original,
                "Targeted migration neither scans nor inserts absent recipes"); checked++;
        require(recipes.get("gtceu:research_station/1_x_gtceu_processing_plant").equals(migrated),
                "Targeted migration retains the existing result"); checked++;
        // The grid sample changes, but already-written data modules keep their original 1x_gtceu_ key.
        var predecessors = java.util.Map.of("uhv", "uv", "uev", "uhv", "uiv", "uev",
                "uxv", "uiv", "opv", "uxv", "max", "opv");
        for (var pair : predecessors.entrySet()) {
            for (String side : Set.of("input", "output")) {
                String suffix = "_energy_" + side + "_hatch";
                String owner = "gtceu:assembly_line/" + pair.getKey() + suffix;
                String study = "1x_gtceu_" + pair.getValue() + suffix;
                require(("gtceu:" + pair.getValue() + suffix).equals(C2RecipeDelta.hatchResearchSample(owner, study)),
                        "C2 study must select the exact old sample " + owner); checked++;
                for (String wrong : Set.of(study.replace("1x_", "2x_"), study.replace("gtceu_", "gtmadvancedhatch_"),
                        study.replace(side, side.equals("input") ? "output" : "input"),
                        "1x_gtceu_" + pair.getKey() + suffix, study + "_4a")) {
                    require(C2RecipeDelta.hatchResearchSample(owner, wrong) == null,
                            "Do not retarget a different study on " + owner); checked++;
                }
                for (String wrong : Set.of(owner.replace("assembly_line/", "assembler/"),
                        owner.replace("gtceu:", "gtladditions:"), owner + "_4a")) {
                    require(C2RecipeDelta.hatchResearchSample(wrong, study) == null,
                            "Do not retarget a different owner " + wrong); checked++;
                }
            }
        }
        require(C2RecipeDelta.hatchResearchSample("gtceu:assembly_line/energy_hatch_uv",
                "1x_gtceu_zpm_energy_input_hatch") == null, "Do not rewrite non-C2 energy hatch samples"); checked++;
        return checked;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

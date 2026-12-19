package com.gtl.enhancedcore.common.recipe;

import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gtl.enhancedcore.common.registration.GridEnergyHatches;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.registries.ForgeRegistries;

/** C2 1.2.3.4 only. Never apply these keys to the merged recipe map. */
public final class C2RecipeDelta {
    private C2RecipeDelta() {}

    private static final Map<String, String> HATCH_STUDIES = hatchStudies();

    private static final Set<String> REPLACED = Set.of(
            "gtceu:assembler/disassembly",
            "minecraft:kjs/gtceu_processing_plant",
            "minecraft:kjs/gtceu_assemble_plant",
            "minecraft:kjs/gtceu_separated_plant",
            "minecraft:kjs/gtceu_mixed_plant",
            "ad_astra:alloy_smelter/calorite_ingot",
            "ad_astra:assembler/calorite_engine",
            "ad_astra:assembler/calorite_tank",
            "ad_astra:assembler/desh_engine",
            "ad_astra:assembler/desh_tank",
            "ad_astra:assembler/engine_frame",
            "ad_astra:assembler/fan",
            "ad_astra:assembler/ostrum_engine",
            "ad_astra:assembler/ostrum_tank",
            "ad_astra:assembler/rocket_fin",
            "ad_astra:assembler/rocket_nose_cone",
            "ad_astra:assembler/steel_engine",
            "ad_astra:assembler/steel_tank",
            "ad_astra:compressor/calorite_plate",
            "ad_astra:compressor/desh_plate",
            "ad_astra:compressor/ostrum_plate",
            "ad_astra:electric_blast_furnace/desh_ingot",
            "ad_astra:electric_blast_furnace/iron_plate",
            "ad_astra:electric_blast_furnace/ostrum_ingot",
            "ad_astra:electric_blast_furnace/steel_plate",
            "ad_astra:fuel_refining/cryo_fuel",
            "ad_astra:implosion_compressor/steel_block_dynamite",
            "ad_astra:implosion_compressor/steel_block_itnt",
            "ad_astra:implosion_compressor/steel_block_powderbarrel",
            "ad_astra:implosion_compressor/steel_block_tnt",
            "ad_astra:kjs/5hcfkzdcz1wept8k78bjzjh2k",
            "ad_astra:kjs/5ndq8egsiwgd7ly1eyhs86qg8",
            "ad_astra:kjs/6klyn7mof1iqyl22f8dpqpm18",
            "ad_astra:kjs/bnv49cn8s9g4dx7l3t7xyz567",
            "ad_astra:kjs/dhzzlg1wx4l5h99m2twjqbn16",
            "ad_astra:kjs/eor53df2ct1ru7jqwj5e0mt2h",
            "ad_astra:lightning_processor/ice_shard",
            "ad_astra:mixer/cryo_fuel",
            "ad_astra_rocketed:assembly_line/tier_7_rocket",
            "ead_astra:electric_implosion_compressor/steel_block",
            "gtceu:assembly_line/dimensionally_transcendent_plasma_forge",
            "gtceu:assembly_line/space_elevator",
            "gtceu:chemical_reactor/benzenediazonium_tetrafluoroborate",
            "gtceu:chemical_reactor/silver_tetrafluoroborate",
            "gtceu:dimensional_focus_engraving_array/fullerene_dust2",
            "gtceu:dimensional_focus_engraving_array/lanthanum_embedded_fullerene_dust2",
            "gtceu:dimensionally_transcendent_plasma_forge/spacetime_ingot",
            "gtceu:distort/polyvinyl_butyral",
            "gtceu:electric_blast_furnace/netherite_ingot",
            "gtceu:fragment_world_collection/make_world_fragments_10",
            "gtceu:fragment_world_collection/make_world_fragments_11",
            "gtceu:fragment_world_collection/make_world_fragments_12",
            "gtceu:large_chemical_reactor/phenylpentanoic_acid",
            "gtceu:large_chemical_reactor/terephthaloyl_chloride_dust",
            "gtceu:nano_forge/black_dwarf_mtter_nanoswarm",
            "gtceu:nano_forge/carbon_nanoswarm",
            "gtceu:nano_forge/copper_nanoswarm",
            "gtceu:nano_forge/cosmicneutronium_nanoswarm",
            "gtceu:nano_forge/draconium_nanoswarm",
            "gtceu:nano_forge/enderium_nanoswarm",
            "gtceu:nano_forge/eternity_nanoswarm",
            "gtceu:nano_forge/glowstone_nanoswarm",
            "gtceu:nano_forge/gold_nanoswarm",
            "gtceu:nano_forge/infuscolium_nanoswarm",
            "gtceu:nano_forge/iridium_nanoswarm",
            "gtceu:nano_forge/iron_nanoswarm",
            "gtceu:nano_forge/naquadah_nanoswarm",
            "gtceu:nano_forge/neutronium_nanoswarm",
            "gtceu:nano_forge/orichalcum_nanoswarm",
            "gtceu:nano_forge/osmium_nanoswarm",
            "gtceu:nano_forge/rhenium_nanoswarm",
            "gtceu:nano_forge/silver_nanoswarm",
            "gtceu:nano_forge/spacetime_nanoswarm",
            "gtceu:nano_forge/starmetal_nanoswarm",
            "gtceu:nano_forge/uruium_nanoswarm",
            "gtceu:nano_forge/vibranium_nanoswarm",
            "gtceu:nano_forge/white_dwarf_mtter_nanoswarm",
            "gtceu:rocket_engine/rocket_engine_fuel_7",
            "kubejs:assembler/dyson_deployment_magnet",
            "kubejs:assembler/high_frequency_laser",
            "kubejs:assembler/low_frequency_laser",
            "kubejs:assembler/medium_frequency_laser",
            "kubejs:assembler/speeding_pipe",
            "kubejs:dimensional_focus_engraving_array/fm_wafer",
            "kubejs:dimensional_focus_engraving_array/high_precision_crystal_soc",
            "kubejs:dimensional_focus_engraving_array/nm_wafer",
            "kubejs:dimensional_focus_engraving_array/pm_wafer",
            "kubejs:dimensional_focus_engraving_array/prepared_cosmic_soc_wafer",
            "kubejs:dimensional_focus_engraving_array/raw_photon_carrying_wafer",
            "kubejs:incubator/glacio_spirit",
            "kubejs:incubator/space_essence",
            "kubejs:lightning_processor/echobone",
            "kubejs:qft/black_body_naquadria_supersolid",
            "kubejs:qft/hyper_stable_self_healing_adhesive",
            "kubejs:world_data_scanner/end_data",
            "kubejs:world_data_scanner/nether_data",
            "kubejs:world_data_scanner/overworld_data",
            "minecraft:kjs/ad_astra_energizer",
            "minecraft:kjs/ad_astra_nasa_workbench",
            "minecraft:kjs/gtmthings_creative_energy_hatch",
            "minecraft:kjs/gtmthings_creative_laser_hatch",
            "minecraft:kjs/space_fermium_boots",
            "minecraft:kjs/space_fermium_chestplate",
            "minecraft:kjs/space_fermium_helmet",
            "minecraft:kjs/space_fermium_leggings");

    public static JsonObject crafting(String id, JsonObject json) {
        if (REPLACED.contains(id)) return null;
        return GridEnergyHatchRecipes.rewrite(new ResourceLocation(id), json);
    }

    // Runs before C2 partitions into ready and deferred builders, including disassembly and research.
    public static boolean keep(GTRecipeBuilder builder) {
        var id = new ResourceLocation(builder.id.getNamespace(),
                builder.recipeType.registryName.getPath() + "/" + builder.id.getPath());
        if (REPLACED.contains(id.toString())) return false;
        if (!GridEnergyHatches.enabled() || !(usesHatch(builder.input) || usesHatch(builder.output))) return true;
        var json = new JsonObject();
        json.add("inputs", builder.capabilitiesToJson(builder.input));
        json.add("outputs", builder.capabilitiesToJson(builder.output));
        var rewritten = GridEnergyHatchRecipes.rewrite(id, json);
        if (rewritten == null) return false;
        // Leave all non-item capabilities, research conditions, chance maps and costs on the original builder.
        if (rewritten != json) {
            update(builder.input, rewritten.getAsJsonObject("inputs"));
            update(builder.output, rewritten.getAsJsonObject("outputs"));
            if (!builder.researchRecipeEntries().isEmpty()) updateResearch(id.toString(), builder);
        }
        return true;
    }

    // Only C2 defers these twelve studies past ordinary JSON rewriting. LuV and ZPM use the normal route.
    private static Map<String, String> hatchStudies() {
        var tiers = List.of("uv", "uhv", "uev", "uiv", "uxv", "opv", "max");
        var studies = new HashMap<String, String>();
        for (int i = 1; i < tiers.size(); i++) {
            for (String suffix : List.of("_energy_input_hatch", "_energy_output_hatch")) {
                studies.put("gtceu:assembly_line/" + tiers.get(i) + suffix, tiers.get(i - 1) + suffix);
            }
        }
        return Map.copyOf(studies);
    }

    /** The study key belongs to the original physical sample, including on existing data modules. */
    public static String hatchResearchSample(String owner, String researchId) {
        String sample = HATCH_STUDIES.get(owner);
        return sample != null && ("1x_gtceu_" + sample).equals(researchId) ? "gtceu:" + sample : null;
    }

    private static void updateResearch(String owner, GTRecipeBuilder builder) {
        if (!(builder.researchRecipeEntries() instanceof List<GTRecipeBuilder.ResearchRecipeEntry> studies)
                || studies.size() != 1) return;
        var study = studies.get(0);
        var sample = hatchResearchSample(owner, study.researchId());
        if (sample == null || !single(study.researchStack(), sample)
                || !single(study.dataStack(), "gtceu:data_module")) return;
        var grid = GridEnergyHatches.replacement(sample);
        if (grid == null || !ForgeRegistries.ITEMS.containsKey(grid)) return;
        var hatch = ForgeRegistries.ITEMS.getValue(grid);
        if (hatch == null || hatch == Items.AIR) return;
        // Do not infer an ID from the new sample, or replace the data stack used by the assembly condition.
        studies.set(0, new GTRecipeBuilder.ResearchRecipeEntry(study.researchId(), new ItemStack(hatch),
                study.dataStack(), study.duration(), study.EUt(), study.CWUt()));
    }

    private static boolean single(ItemStack stack, String id) {
        return stack != null && stack.getCount() == 1 && !stack.hasTag()
                && new ResourceLocation(id).equals(ForgeRegistries.ITEMS.getKey(stack.getItem()));
    }

    private static boolean usesHatch(Map<RecipeCapability<?>, List<Content>> map) {
        for (var entry : map.getOrDefault(ItemRecipeCapability.CAP, List.of())) {
            if (!(entry.content instanceof Ingredient ingredient)) continue;
            var inner = ingredient instanceof SizedIngredient sized ? sized.getInner() : ingredient;
            // Do not resolve unbound tags on C2 preparation workers.
            var json = inner.toJson();
            if (!json.isJsonObject()) continue;
            var item = json.getAsJsonObject().get("item");
            if (item != null && GridEnergyHatches.replacement(item.getAsString()) != null) return true;
        }
        return false;
    }

    private static void update(Map<RecipeCapability<?>, List<Content>> map, JsonObject json) {
        if (!json.has("item")) return;
        var items = new JsonObject();
        items.add("item", json.get("item"));
        var replacement = GTRecipeSerializer.SERIALIZER.capabilitiesFromJson(items).get(ItemRecipeCapability.CAP);
        if (replacement == null) throw new IllegalStateException("Missing C2 item capability after grid rewrite");
        map.put(ItemRecipeCapability.CAP, replacement);
    }
}

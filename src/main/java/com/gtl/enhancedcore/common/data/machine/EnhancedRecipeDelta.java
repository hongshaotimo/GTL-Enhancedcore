package com.gtl.enhancedcore.common.data.machine;

import com.gregtechceu.gtceu.api.machine.multiblock.CleanroomType;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import org.gtlcore.gtlcore.api.machine.multiblock.GTLCleanroomType;
import org.gtlcore.gtlcore.common.recipe.condition.GravityCondition;

/** 增强版手写工艺。仅在物品和流体注册完成后调用一次。 */
public final class EnhancedRecipeDelta {
    private EnhancedRecipeDelta() {}

    private static GTRecipeBuilder machine(String name, String id) {
        var key = new ResourceLocation("gtceu", name);
        if (!(BuiltInRegistries.RECIPE_TYPE.get(key) instanceof GTRecipeType type)) {
            throw new IllegalStateException("Missing GT recipe type " + key + " for " + id);
        }
        return type.recipeBuilder(new ResourceLocation(id));
    }

    private static ItemStack item(String id, int count) {
        var value = BuiltInRegistries.ITEM.getOptional(new ResourceLocation(id))
                .orElseThrow(() -> new IllegalStateException("Missing delta item " + id));
        return new ItemStack(value, count);
    }

    private static FluidIngredient fluid(String id, long amount) {
        var value = BuiltInRegistries.FLUID.getOptional(new ResourceLocation(id))
                .orElseThrow(() -> new IllegalStateException("Missing delta fluid " + id));
        return FluidIngredient.of(amount, value);
    }

    private static ItemStack trident() {
        var stack = item("minecraft:trident", 1);
        stack.setDamageValue(230);
        stack.enchant(Enchantments.CHANNELING, 1);
        return stack;
    }

    private static ItemStack singularity() {
        var stack = item("avaritia:singularity", 1);
        stack.getOrCreateTag().putString("Id", "avaritia:spacetime");
        return stack;
    }

    public static void registerRecipes(Consumer<FinishedRecipe> provider) {
        machine_progression1(provider);
        machine_components1(provider);
        polymer_materials1(provider);
        trace_metals1(provider);
        advanced_chemistry1(provider);
        fullerene_chemistry1(provider);
        void_resources1(provider);
        biological_processing1(provider);
        circuit_boards1(provider);
        high_energy_processing1(provider);
        petrochemistry1(provider);
        nanotechnology1(provider);
        nanotechnology2(provider);
        nanotechnology3(provider);
        nuclear_rocket_fuels1(provider);
        trinium_chemistry1(provider);
        integration_vanilla1(provider);
        integration_space1(provider);
        integration_space2(provider);
        custom_materials1(provider);
        custom_materials2(provider);
        custom_materials3(provider);
        custom_components1(provider);
        custom_space1(provider);
        custom_fishbig1(provider);
        custom_crystals1(provider);
        custom_storage1(provider);
        custom_storage2(provider);
        custom_tools1(provider);
        custom_exotic1(provider);
        custom_singularities1(provider);
        custom_singularities2(provider);
        custom_machine_modes1(provider);
        custom_water1(provider);
        custom_block_conversion1(provider);
        custom_photochemistry1(provider);
        custom_wood_processing1(provider);
        custom_wireless_hatches1(provider);
        custom_mold_recipes1(provider);
        custom_lens_recipes1(provider);
        custom_lens_recipes2(provider);
        custom_lens_recipes3(provider);
        custom_lens_recipes4(provider);
        custom_lens_recipes5(provider);
        custom_medical1(provider);
        stone_dust_distortion1(provider);
    }

    private static void machine_progression1(Consumer<FinishedRecipe> provider) {
        // 174  machine_progression
        machine("assembly_line", "gtceu:dimensionally_transcendent_plasma_forge")
                .inputItems(item("gtceu:black_titanium_frame", 16))
                .inputItems(item("kubejs:dimensional_bridge_casing", 8))
                .inputItems(item("gtceu:super_blast_smelter", 16))
                .inputItems(item("gtmadvancedhatch:uiv_2a_net_energy_input_hatch", 4))
                .inputItems(item("gtceu:echoite_hex_wire", 8))
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/uiv")), 32)
                .inputItems(item("gtceu:zpm_quantum_chest", 16))
                .inputItems(item("gtceu:zpm_quantum_tank", 16))
                .inputItems(item("gtceu:uiv_field_generator", 16))
                .inputItems(item("gtceu:uiv_electric_pump", 8))
                .inputItems(item("gtlcore:extremely_max_battery", 1))
                .inputItems(item("gtceu:uruium_nanoswarm", 16))
                .inputItems(item("gtceu:astraltitanium_plate", 64))
                .inputItems(item("gtceu:arceusalloy2b_plate", 64))
                .inputItems(item("gtceu:double_hassium_plate", 32))
                .inputItems(item("gtceu:double_hastelloyx_78_plate", 32))
                .inputFluids(fluid("gtceu:mutated_living_solder", 12960L))
                .inputFluids(fluid("gtceu:transition", 5760L))
                .inputFluids(fluid("gtceu:hastelloyx_78", 5760L))
                .inputFluids(fluid("gtceu:hastelloyk_243", 5760L))
                .outputItems(item("gtceu:dimensionally_transcendent_plasma_forge", 1))
                .EUt(31457280L)
                .duration(4000)
                .stationResearch(research -> research.researchStack(item("gtceu:stellar_forge", 1)).dataStack(item("gtceu:data_module", 1)).EUt(31457280).CWUt(4096))
                .save(provider);
    }

    private static void machine_components1(Consumer<FinishedRecipe> provider) {
        // 254  machine_components
        machine("assembly_line", "gtceu:space_elevator")
                .inputItems(item("gtceu:gravitation_engine_unit", 16))
                .inputItems(item("gtceu:uv_field_generator", 8))
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/uhv")), 8)
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/uv")), 16)
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/zpm")), 32)
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/luv")), 64)
                .inputItems(item("kubejs:module_connector", 4))
                .inputItems(item("gtceu:indium_tin_barium_titanium_cuprate_hex_wire", 32))
                .inputItems(item("gtceu:uranium_rhodium_dinaquadide_hex_wire", 16))
                .inputItems(item("gtceu:enriched_naquadah_trinium_europium_duranide_hex_wire", 8))
                .inputItems(item("gtceu:americium_huge_restrictive_item_pipe", 48))
                .inputItems(item("gtceu:duranium_huge_fluid_pipe", 48))
                .inputItems(item("gtceu:carbon_nanoswarm", 64))
                .inputItems(item("gtceu:carbon_nanoswarm", 64))
                .inputItems(item("gtceu:double_pikyonium_plate", 32))
                .inputItems(item("gtceu:double_orichalcum_plate", 16))
                .outputItems(item("gtceu:space_elevator", 1))
                .inputFluids(fluid("gtceu:soldering_alloy", 4096L))
                .inputFluids(fluid("gtceu:mendelevium", 4096L))
                .inputFluids(fluid("gtceu:nobelium", 4096L))
                .inputFluids(fluid("gtceu:lawrencium", 4096L))
                .EUt(491520L)
                .duration(1600)
                .stationResearch(research -> research.researchStack(item("kubejs:disabled_rocket_tier_7", 1)).EUt(491520).dataStack(item("gtceu:data_module", 1)).CWUt(64))
                .save(provider);
    }

    private static void polymer_materials1(Consumer<FinishedRecipe> provider) {
        // 432  polymer_materials
        machine("chemical_reactor", "gtceu:benzenediazonium_tetrafluoroborate")
                .inputItems(item("gtceu:sodium_nitrite_dust", 4))
                .inputFluids(fluid("gtceu:hydrochloric_acid", 1000L))
                .inputFluids(fluid("gtceu:fluoroboric_acide", 2000L))
                .outputFluids(fluid("gtceu:benzenediazonium_tetrafluoroborate", 1000L))
                .outputFluids(fluid("minecraft:water", 2000L))
                .outputItems(item("gtceu:salt_dust", 2))
                .EUt(30720L)
                .duration(130)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);
    }

    private static void trace_metals1(Consumer<FinishedRecipe> provider) {
        // 439  trace_metals
        machine("macerator", "echodustminecraft:echo_shard")
                .inputItems(item("minecraft:echo_shard", 1))
                .outputItems(item("gtceu:echo_shard_dust", 1))
                .EUt(7L)
                .duration(100)
                .save(provider);
    }

    private static void advanced_chemistry1(Consumer<FinishedRecipe> provider) {
        // 470  advanced_chemistry
        machine("chemical_reactor", "gtceu:silver_tetrafluoroborate")
                .inputItems(item("gtceu:silver_dust", 6))
                .inputFluids(fluid("gtceu:boron_fluoride", 2000L))
                .inputFluids(fluid("gtceu:oxygen", 3000L))
                .outputFluids(fluid("gtceu:silver_tetrafluoroborate", 6000L))
                .outputItems(item("gtceu:boron_trioxide_dust", 5))
                .EUt(122880L)
                .duration(200)
                .save(provider);
    }

    private static void fullerene_chemistry1(Consumer<FinishedRecipe> provider) {
        // 564  fullerene_chemistry
        machine("large_chemical_reactor", "gtceu:phenylpentanoic_acid")
                .notConsumableFluid(fluid("gtceu:trimethyltin_chloride", 1000L))
                .inputFluids(fluid("minecraft:water", 2000L))
                .inputFluids(fluid("gtceu:hydroiodic_acid", 1000L))
                .inputFluids(fluid("gtceu:acrylonitrile", 1000L))
                .inputFluids(fluid("gtceu:styrene", 1000L))
                .outputFluids(fluid("gtceu:phenylpentanoic_acid", 1000L))
                .outputFluids(fluid("gtceu:ammonia", 1000L))
                .outputItems(item("gtceu:aluminium_hydride_dust", 4))
                .outputItems(item("gtceu:lithium_iodide_dust", 2))
                .EUt(8000000L)
                .duration(200)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);
    }

    private static void void_resources1(Consumer<FinishedRecipe> provider) {
        // 778  void_resources
        machine("incubator", "kubejs:space_essence")
                .inputItems(item("ae2:sky_dust", 1))
                .inputItems(item("gtceu:tiny_nether_star_dust", 1))
                .inputFluids(fluid("gtceu:biomass", 100L))
                .inputFluids(fluid("gtceu:sterilized_growth_medium", 100L))
                .outputItems(item("kubejs:space_essence", 1))
                .EUt(480L)
                .duration(1200)
                .save(provider);
    }

    private static void biological_processing1(Consumer<FinishedRecipe> provider) {
        // 3081  biological_processing
        machine("dimensionally_transcendent_plasma_forge", "gtceu:spacetime_ingot")
                .notConsumable(item("kubejs:ingot_field_shape", 64))
                .notConsumable(item("gtlcore:spacetimebendingcore", 64))
                .inputFluids(fluid("gtceu:spacetime", 1000L))
                .inputFluids(fluid("gtceu:raw_star_matter_plasma", 1000L))
                .outputFluids(fluid("gtceu:dimensionallytranscendentresidue", 100L))
                .outputItems(item("gtceu:spacetime_ingot", 8))
                .EUt(2013265920L)
                .duration(6400)
                .blastFurnaceTemp(62000)
                .save(provider);
    }

    private static void circuit_boards1(Consumer<FinishedRecipe> provider) {
        // 3468  circuit_boards
        machine("dimensional_focus_engraving_array", "kubejs:raw_photon_carrying_wafer")
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .circuitMeta(20)
                .inputFluids(fluid("gtceu:photoresist", 100L))
                .outputItems(item("kubejs:raw_photon_carrying_wafer", 1))
                .EUt(1966080L)
                .duration(600)
                .CWUt(1)
                .scannerResearch(research -> research.researchStack(item("kubejs:raw_photon_carrying_wafer", 1)).dataStack(item("gtceu:data_module", 1)).EUt(1966080).duration(2400))
                .save(provider);

        // 3469  circuit_boards
        machine("dimensional_focus_engraving_array", "kubejs:prepared_cosmic_soc_wafer")
                .inputItems(item("kubejs:taranium_wafer", 1))
                .circuitMeta(19)
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 100L))
                .outputItems(item("kubejs:prepared_cosmic_soc_wafer", 1))
                .EUt(31457280L)
                .duration(4800)
                .CWUt(8)
                .scannerResearch(research -> research.researchStack(item("kubejs:prepared_cosmic_soc_wafer", 1)).dataStack(item("gtceu:data_module", 1)).EUt(31457280).duration(2400))
                .save(provider);

        // 3470  circuit_boards
        machine("dimensional_focus_engraving_array", "kubejs:high_precision_crystal_soc")
                .inputItems(item("gtceu:crystal_soc", 1))
                .circuitMeta(21)
                .inputFluids(fluid("gtceu:euv_photoresist", 100L))
                .outputItems(item("kubejs:high_precision_crystal_soc", 1))
                .EUt(7864320L)
                .duration(2400)
                .CWUt(2)
                .scannerResearch(research -> research.researchStack(item("kubejs:high_precision_crystal_soc", 1)).dataStack(item("gtceu:data_module", 1)).EUt(7864320).duration(2400))
                .save(provider);

        // 3471  circuit_boards
        machine("dimensional_focus_engraving_array", "kubejs:nm_wafer")
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .circuitMeta(27)
                .inputFluids(fluid("gtceu:photoresist", 100L))
                .outputItems(item("kubejs:nm_wafer", 1))
                .EUt(491520L)
                .duration(900)
                .CWUt(1)
                .scannerResearch(research -> research.researchStack(item("kubejs:nm_wafer", 1)).dataStack(item("gtceu:data_module", 1)).EUt(491520).duration(2400))
                .save(provider);

        // 3472  circuit_boards
        machine("dimensional_focus_engraving_array", "kubejs:pm_wafer")
                .inputItems(item("kubejs:taranium_wafer", 1))
                .circuitMeta(18)
                .inputFluids(fluid("gtceu:euv_photoresist", 100L))
                .outputItems(item("kubejs:pm_wafer", 1))
                .EUt(1966080L)
                .duration(1800)
                .CWUt(2)
                .scannerResearch(research -> research.researchStack(item("kubejs:pm_wafer", 1)).dataStack(item("gtceu:data_module", 1)).EUt(1966080).duration(2400))
                .save(provider);

        // 3473  circuit_boards
        machine("dimensional_focus_engraving_array", "kubejs:fm_wafer")
                .inputItems(item("kubejs:pm_wafer", 1))
                .circuitMeta(17)
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 100L))
                .outputItems(item("kubejs:fm_wafer", 1))
                .EUt(7864320L)
                .duration(2700)
                .CWUt(4)
                .scannerResearch(research -> research.researchStack(item("kubejs:fm_wafer", 1)).dataStack(item("gtceu:data_module", 1)).EUt(7864320).duration(2400))
                .save(provider);
    }

    private static void high_energy_processing1(Consumer<FinishedRecipe> provider) {
        // 3725  high_energy_processing
        machine("implosion_compressor", "kubejs:space_steel_block_powderbarrel")
                .inputItems(item("kubejs:space_steel_plate", 4))
                .inputItems(item("gtceu:dense_tungsten_steel_plate", 2))
                .inputItems(item("gtceu:powderbarrel", 8))
                .outputItems(item("kubejs:space_steel_block", 1))
                .chancedOutput(item("gtceu:dark_ash_dust", 1), 2500, 0)
                .EUt(30L)
                .duration(20)
                .save(provider);

        // 3726  high_energy_processing
        machine("implosion_compressor", "kubejs:space_steel_block_tnt")
                .inputItems(item("kubejs:space_steel_plate", 4))
                .inputItems(item("gtceu:dense_tungsten_steel_plate", 2))
                .inputItems(item("minecraft:tnt", 4))
                .outputItems(item("kubejs:space_steel_block", 1))
                .chancedOutput(item("gtceu:dark_ash_dust", 1), 2500, 0)
                .EUt(30L)
                .duration(20)
                .save(provider);

        // 3727  high_energy_processing
        machine("implosion_compressor", "kubejs:space_steel_block_dynamite")
                .inputItems(item("kubejs:space_steel_plate", 4))
                .inputItems(item("gtceu:dense_tungsten_steel_plate", 2))
                .inputItems(item("gtceu:dynamite", 2))
                .outputItems(item("kubejs:space_steel_block", 1))
                .chancedOutput(item("gtceu:dark_ash_dust", 1), 2500, 0)
                .EUt(30L)
                .duration(20)
                .save(provider);

        // 3728  high_energy_processing
        machine("implosion_compressor", "kubejs:space_steel_block_itnt")
                .inputItems(item("kubejs:space_steel_plate", 4))
                .inputItems(item("gtceu:dense_tungsten_steel_plate", 2))
                .inputItems(item("gtceu:industrial_tnt", 1))
                .outputItems(item("kubejs:space_steel_block", 1))
                .chancedOutput(item("gtceu:dark_ash_dust", 1), 2500, 0)
                .EUt(30L)
                .duration(20)
                .save(provider);

        // 3729  high_energy_processing
        machine("electric_implosion_compressor", "ekubejs:space_steel_block")
                .inputItems(item("kubejs:space_steel_plate", 4))
                .inputItems(item("gtceu:dense_tungsten_steel_plate", 2))
                .outputItems(item("kubejs:space_steel_block", 1))
                .EUt(491520L)
                .duration(1)
                .save(provider);
    }

    private static void petrochemistry1(Consumer<FinishedRecipe> provider) {
        // 3929  petrochemistry
        machine("assembler", "kubejs:dyson_deployment_magnet")
                .inputItems(item("gtmadvancedhatch:uiv_2a_net_energy_output_hatch", 1))
                .inputItems(item("gtceu:superconducting_coil", 4))
                .inputItems(item("kubejs:pm_chip", 8))
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/uiv")), 4)
                .inputItems(item("gtceu:neutronium_plate", 6))
                .outputItems(item("kubejs:dyson_deployment_magnet", 1))
                .inputFluids(fluid("gtceu:mutated_living_solder", 1296L))
                .EUt(31457280L)
                .duration(600)
                .save(provider);

        // 3943  petrochemistry
        machine("mixer", "kubejs:cryo_fuel")
                .inputItems(item("kubejs:ice_shard", 16))
                .inputFluids(fluid("gtceu:cetane_boosted_diesel", 1000L))
                .inputFluids(fluid("gtceu:explosivehydrazine", 1000L))
                .outputFluids(fluid("kubejs:cryo_fuel", 1000L))
                .EUt(7680L)
                .duration(320)
                .save(provider);
    }

    private static void nanotechnology1(Consumer<FinishedRecipe> provider) {
        // 3981  nanotechnology
        machine("incubator", "kubejs:glacio_spirit")
                .notConsumable(item("kubejs:glacio_spirit", 64))
                .inputItems(item("gtceu:celestine_dust", 16))
                .inputItems(item("kubejs:essence", 1))
                .inputFluids(fluid("gtceu:ice", 900L))
                .outputItems(item("kubejs:glacio_spirit", 64))
                .EUt(30720L)
                .duration(2000)
                .save(provider);

        // 3991  nanotechnology
        machine("nano_forge", "gtceu:carbon_nanoswarm")
                .circuitMeta(21)
                .inputItems(item("gtceu:carbon_block", 64))
                .inputItems(item("gtceu:soc", 64))
                .outputItems(item("gtceu:carbon_nanoswarm", 64))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .inputFluids(fluid("gtceu:lubricant", 20000L))
                .duration(40000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3992  nanotechnology
        machine("nano_forge", "gtceu:glowstone_nanoswarm")
                .circuitMeta(17)
                .inputItems(item("minecraft:glowstone", 64))
                .inputItems(item("gtceu:advanced_soc", 64))
                .outputItems(item("gtceu:glowstone_nanoswarm", 64))
                .inputFluids(fluid("gtceu:uu_amplifier", 10000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .inputFluids(fluid("gtceu:lubricant", 20000L))
                .duration(160000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3993  nanotechnology
        machine("nano_forge", "gtceu:copper_nanoswarm")
                .circuitMeta(28)
                .inputItems(item("minecraft:copper_block", 8))
                .inputItems(item("gtceu:soc", 8))
                .outputItems(item("gtceu:copper_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadah", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 10000L))
                .inputFluids(fluid("gtceu:bismuth", 10000L))
                .duration(20000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3994  nanotechnology
        machine("nano_forge", "gtceu:iron_nanoswarm")
                .circuitMeta(23)
                .inputItems(item("minecraft:iron_block", 8))
                .inputItems(item("gtceu:soc", 8))
                .outputItems(item("gtceu:iron_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadah", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 10000L))
                .inputFluids(fluid("gtceu:bismuth", 10000L))
                .duration(20000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3995  nanotechnology
        machine("nano_forge", "gtceu:gold_nanoswarm")
                .circuitMeta(20)
                .inputItems(item("minecraft:gold_block", 8))
                .inputItems(item("gtceu:soc", 16))
                .outputItems(item("gtceu:gold_nanoswarm", 1))
                .inputFluids(fluid("gtceu:enriched_naquadah", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .inputFluids(fluid("gtceu:bismuth", 20000L))
                .duration(20000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3996  nanotechnology
        machine("nano_forge", "gtceu:silver_nanoswarm")
                .circuitMeta(24)
                .inputItems(item("gtceu:silver_block", 8))
                .inputItems(item("gtceu:soc", 16))
                .outputItems(item("gtceu:silver_nanoswarm", 1))
                .inputFluids(fluid("gtceu:enriched_naquadah", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .inputFluids(fluid("gtceu:bismuth", 20000L))
                .duration(20000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3997  nanotechnology
        machine("nano_forge", "gtceu:iridium_nanoswarm")
                .circuitMeta(32)
                .inputItems(item("gtceu:iridium_block", 8))
                .inputItems(item("gtceu:soc", 32))
                .outputItems(item("gtceu:iridium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadria", 2000L))
                .inputFluids(fluid("gtceu:hafnium", 8000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .duration(40000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3998  nanotechnology
        machine("nano_forge", "gtceu:osmium_nanoswarm")
                .circuitMeta(19)
                .inputItems(item("gtceu:osmium_block", 8))
                .inputItems(item("gtceu:soc", 32))
                .outputItems(item("gtceu:osmium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadria", 2000L))
                .inputFluids(fluid("gtceu:hafnium", 8000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .duration(40000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 3999  nanotechnology
        machine("nano_forge", "gtceu:rhenium_nanoswarm")
                .circuitMeta(25)
                .inputItems(item("gtceu:rhenium_block", 8))
                .inputItems(item("gtceu:soc", 64))
                .outputItems(item("gtceu:rhenium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadria", 2000L))
                .inputFluids(fluid("gtceu:uu_amplifier", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .duration(80000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 4000  nanotechnology
        machine("nano_forge", "gtceu:naquadah_nanoswarm")
                .circuitMeta(29)
                .inputItems(item("gtceu:naquadah_block", 8))
                .inputItems(item("gtceu:advanced_soc", 16))
                .outputItems(item("gtceu:naquadah_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadria", 8000L))
                .inputFluids(fluid("gtceu:uu_amplifier", 2000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 20000L))
                .duration(160000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 4001  nanotechnology
        machine("nano_forge", "gtceu:neutronium_nanoswarm")
                .circuitMeta(32)
                .inputItems(item("gtceu:neutronium_block", 8))
                .inputItems(item("gtceu:soc", 64))
                .inputItems(item("gtceu:advanced_soc", 32))
                .outputItems(item("gtceu:neutronium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:neutronium", 4000L))
                .inputFluids(fluid("gtceu:uu_amplifier", 2000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 20000L))
                .duration(320000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);
    }

    private static void nanotechnology2(Consumer<FinishedRecipe> provider) {
        // 4002  nanotechnology
        machine("nano_forge", "gtceu:orichalcum_nanoswarm")
                .circuitMeta(18)
                .inputItems(item("gtceu:orichalcum_block", 8))
                .inputItems(item("gtceu:advanced_soc", 64))
                .inputItems(item("gtceu:advanced_soc", 64))
                .outputItems(item("gtceu:orichalcum_nanoswarm", 1))
                .inputFluids(fluid("gtceu:neutronium", 8000L))
                .inputFluids(fluid("gtceu:uu_amplifier", 4000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 40000L))
                .duration(320000)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 4003  nanotechnology
        machine("nano_forge", "gtceu:enderium_nanoswarm")
                .circuitMeta(29)
                .inputItems(item("gtceu:enderium_block", 8))
                .inputItems(item("gtceu:advanced_soc", 64))
                .inputItems(item("gtceu:advanced_soc", 64))
                .outputItems(item("gtceu:enderium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:neutronium", 8000L))
                .inputFluids(fluid("gtceu:uu_amplifier", 4000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 40000L))
                .duration(20000)
                .EUt(7864320L)
                .addData("nano_forge_tier", 2)
                .save(provider);

        // 4004  nanotechnology
        machine("nano_forge", "gtceu:infuscolium_nanoswarm")
                .circuitMeta(22)
                .inputItems(item("gtceu:infuscolium_block", 8))
                .inputItems(item("gtceu:advanced_soc", 64))
                .inputItems(item("gtceu:highly_advanced_soc", 32))
                .outputItems(item("gtceu:infuscolium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:neutronium", 8000L))
                .inputFluids(fluid("gtceu:uu_amplifier", 4000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 40000L))
                .duration(20000)
                .EUt(7864320L)
                .addData("nano_forge_tier", 2)
                .save(provider);

        // 4005  nanotechnology
        machine("nano_forge", "gtceu:uruium_nanoswarm")
                .circuitMeta(19)
                .inputItems(item("gtceu:uruium_block", 8))
                .inputItems(item("gtceu:advanced_soc", 64))
                .inputItems(item("gtceu:highly_advanced_soc", 64))
                .outputItems(item("gtceu:uruium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 20000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 40000L))
                .inputFluids(fluid("gtceu:super_mutated_living_solder", 40000L))
                .duration(40000)
                .EUt(7864320L)
                .addData("nano_forge_tier", 2)
                .save(provider);

        // 4006  nanotechnology
        machine("nano_forge", "gtceu:vibranium_nanoswarm")
                .circuitMeta(19)
                .inputItems(item("gtceu:vibranium_block", 8))
                .inputItems(item("gtceu:highly_advanced_soc", 64))
                .inputItems(item("gtceu:highly_advanced_soc", 64))
                .outputItems(item("gtceu:vibranium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 20000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 40000L))
                .inputFluids(fluid("gtceu:super_mutated_living_solder", 40000L))
                .duration(40000)
                .EUt(7864320L)
                .addData("nano_forge_tier", 2)
                .save(provider);

        // 4007  nanotechnology
        machine("nano_forge", "gtceu:starmetal_nanoswarm")
                .circuitMeta(30)
                .inputItems(item("gtceu:starmetal_block", 8))
                .inputItems(item("gtceu:highly_advanced_soc", 64))
                .inputItems(item("gtceu:highly_advanced_soc", 64))
                .inputItems(item("gtceu:exquisite_glass_gem", 64))
                .inputItems(item("gtceu:exquisite_amethyst_gem", 64))
                .outputItems(item("gtceu:starmetal_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 40000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 80000L))
                .inputFluids(fluid("gtceu:super_mutated_living_solder", 80000L))
                .duration(80000)
                .EUt(7864320L)
                .addData("nano_forge_tier", 2)
                .save(provider);

        // 4008  nanotechnology
        machine("nano_forge", "gtceu:draconium_nanoswarm")
                .circuitMeta(26)
                .inputItems(item("gtceu:draconium_block", 8))
                .inputItems(item("gtceu:highly_advanced_soc_wafer", 32))
                .inputItems(item("kubejs:optical_ram_wafer", 32))
                .inputItems(item("kubejs:optical_soc", 32))
                .inputItems(item("kubejs:exotic_processing_core", 8))
                .outputItems(item("gtceu:draconium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 40000L))
                .inputFluids(fluid("gtceu:mutated_living_solder", 80000L))
                .inputFluids(fluid("gtceu:super_mutated_living_solder", 80000L))
                .duration(160000)
                .EUt(7864320L)
                .addData("nano_forge_tier", 2)
                .save(provider);

        // 4009  nanotechnology
        machine("nano_forge", "gtceu:cosmicneutronium_nanoswarm")
                .circuitMeta(31)
                .inputItems(item("gtceu:cosmicneutronium_block", 8))
                .inputItems(item("kubejs:optical_soc", 32))
                .inputItems(item("kubejs:exotic_wafer", 32))
                .inputItems(item("kubejs:cosmic_ram_wafer", 16))
                .inputItems(item("kubejs:cosmic_processing_unit_core", 8))
                .outputItems(item("gtceu:cosmicneutronium_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 40000L))
                .inputFluids(fluid("gtceu:crystalmatrix", 40000L))
                .inputFluids(fluid("gtceu:liquid_cosmic_mesh", 40000L))
                .duration(20000)
                .EUt(125829120L)
                .addData("nano_forge_tier", 3)
                .save(provider);

        // 4010  nanotechnology
        machine("nano_forge", "gtceu:white_dwarf_mtter_nanoswarm")
                .circuitMeta(30)
                .inputItems(item("gtceu:white_dwarf_mtter_block", 8))
                .inputItems(item("kubejs:cosmic_processing_unit_core", 8))
                .outputItems(item("gtceu:white_dwarf_mtter_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 40000L))
                .inputFluids(fluid("gtceu:neutronium", 40000L))
                .inputFluids(fluid("gtceu:cosmic_element", 40000L))
                .duration(10000)
                .EUt(125829120L)
                .addData("nano_forge_tier", 3)
                .save(provider);

        // 4011  nanotechnology
        machine("nano_forge", "gtceu:black_dwarf_mtter_nanoswarm")
                .circuitMeta(30)
                .inputItems(item("gtceu:black_dwarf_mtter_block", 8))
                .inputItems(item("kubejs:cosmic_processing_unit_core", 8))
                .outputItems(item("gtceu:black_dwarf_mtter_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 40000L))
                .inputFluids(fluid("gtceu:neutronium", 40000L))
                .inputFluids(fluid("gtceu:cosmic_element", 40000L))
                .duration(10000)
                .EUt(125829120L)
                .addData("nano_forge_tier", 3)
                .save(provider);

        // 4012  nanotechnology
        machine("nano_forge", "gtceu:spacetime_nanoswarm")
                .circuitMeta(27)
                .notConsumable(item("kubejs:quantum_anomaly", 1))
                .inputItems(item("gtceu:spacetime_block", 8))
                .inputItems(item("kubejs:eigenfolded_kerr_manifold", 4))
                .inputItems(item("kubejs:supracausal_ram_wafer", 16))
                .inputItems(item("kubejs:supracausal_processing_core", 8))
                .outputItems(item("gtceu:spacetime_nanoswarm", 1))
                .inputFluids(fluid("gtceu:uu_matter", 80000L))
                .inputFluids(fluid("gtceu:infinity", 40000L))
                .inputFluids(fluid("gtceu:temporalfluid", 40000L))
                .duration(40000)
                .EUt(125829120L)
                .addData("nano_forge_tier", 3)
                .save(provider);

        // 4014  nanotechnology
        machine("nano_forge", "gtceu:eternity_nanoswarm")
                .circuitMeta(27)
                .notConsumable(item("kubejs:quantum_anomaly", 1))
                .notConsumable(item("kubejs:eternity_catalyst", 1))
                .inputItems(item("gtceu:neutronium_nanoswarm", 1))
                .inputItems(item("gtceu:eternity_block", 8))
                .inputItems(item("kubejs:ctc_computational_unit", 8))
                .outputItems(item("gtceu:eternity_nanoswarm", 1))
                .inputFluids(fluid("gtceu:spatialfluid", 80000L))
                .inputFluids(fluid("gtceu:exciteddtsc", 80000L))
                .inputFluids(fluid("gtceu:primordialmatter", 80000L))
                .duration(160000)
                .EUt(125829120L)
                .addData("nano_forge_tier", 3)
                .save(provider);
    }

    private static void nanotechnology3(Consumer<FinishedRecipe> provider) {
        // 4024  nanotechnology
        machine("large_chemical_reactor", "gtceu:terephthaloyl_chloride_dust")
                .inputFluids(fluid("gtceu:thionyl_chloride", 20000L))
                .inputFluids(fluid("gtceu:dimethylterephthalate", 5000L))
                .inputFluids(fluid("gtceu:carbon_dioxide", 6000L))
                .outputItems(item("gtceu:terephthaloyl_chloride_dust", 64))
                .outputItems(item("gtceu:terephthaloyl_chloride_dust", 48))
                .outputFluids(fluid("gtceu:diluted_hydrochloric_acid", 20000L))
                .outputFluids(fluid("gtceu:sulfur_dioxide", 20000L))
                .EUt(1920L)
                .duration(240)
                .save(provider);

        // 4041  nanotechnology
        machine("distort", "gtceu:polyvinyl_butyral")
                .notConsumable(item("gtceu:carbon_nanoswarm", 1))
                .inputItems(item("gtceu:carbon_dust", 96))
                .inputItems(item("gtceu:rutile_dust", 4))
                .inputFluids(fluid("gtceu:hydrogen", 52000L))
                .inputFluids(fluid("gtceu:oxygen", 32000L))
                .inputFluids(fluid("gtceu:chlorine", 4000L))
                .inputFluids(fluid("gtceu:propene", 16000L))
                .inputFluids(fluid("gtceu:ethylene", 10000L))
                .outputFluids(fluid("gtceu:polyvinyl_butyral", 36864L))
                .EUt(491520L)
                .duration(240)
                .blastFurnaceTemp(6000)
                .save(provider);

        // 4091  nanotechnology
        machine("assembler", "kubejs:speeding_pipe")
                .inputItems(item("kubejs:fluid_pipe_duct", 1))
                .inputItems(item("gtceu:stainless_steel_huge_fluid_pipe", 1))
                .inputItems(item("gtceu:blue_alloy_rod", 16))
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/ev")), 1)
                .inputItems(item("gtceu:mercury_barium_calcium_cuprate_single_wire", 32))
                .inputItems(item("gtceu:beryllium_plate", 32))
                .outputItems(item("kubejs:speeding_pipe", 1))
                .inputFluids(fluid("gtceu:mar_m_200_steel", 576L))
                .EUt(1920L)
                .duration(200)
                .save(provider);
    }

    private static void nuclear_rocket_fuels1(Consumer<FinishedRecipe> provider) {
        // 4165  nuclear_rocket_fuels
        machine("fuel_refining", "kubejs:cryo_fuel")
                .inputItems(item("kubejs:ice_shard", 8))
                .inputItems(item("gtceu:carbon_dust", 60))
                .inputFluids(fluid("gtceu:hydrogen", 42000L))
                .inputFluids(fluid("gtceu:oxygen", 20000L))
                .inputFluids(fluid("gtceu:nitrogen", 8000L))
                .inputFluids(fluid("gtceu:heavy_fuel", 1000L))
                .inputFluids(fluid("gtceu:light_fuel", 4000L))
                .outputFluids(fluid("kubejs:cryo_fuel", 8000L))
                .EUt(30720L)
                .circuitMeta(9)
                .duration(6400)
                .blastFurnaceTemp(10000)
                .save(provider);
    }

    private static void trinium_chemistry1(Consumer<FinishedRecipe> provider) {
        // 4516  trinium_chemistry
        machine("rocket_engine", "gtceu:rocket_engine_fuel_7")
                .inputFluids(fluid("kubejs:cryo_fuel", 10L))
                .duration(120)
                .EUt(-2048L)
                .save(provider);

        // 4524  trinium_chemistry
        machine("fragment_world_collection", "gtceu:make_world_fragments_10")
                .inputItems(item("gtlcore:world_fragments_overworld", 1))
                .notConsumable(item("kubejs:disabled_rocket_tier_6", 1))
                .inputFluids(fluid("kubejs:cryo_fuel", 16000L))
                .chancedOutput(item("gtlcore:miracle_crystal", 1), 1, 0)
                .outputItems(item("gtlcore:world_fragments_pluto", 1))
                .circuitMeta(32)
                .duration(200)
                .EUt(8L)
                .save(provider);

        // 4525  trinium_chemistry
        machine("fragment_world_collection", "gtceu:make_world_fragments_11")
                .inputItems(item("gtlcore:world_fragments_overworld", 1))
                .notConsumable(item("kubejs:disabled_rocket_tier_6", 1))
                .inputFluids(fluid("kubejs:cryo_fuel", 16000L))
                .chancedOutput(item("gtlcore:miracle_crystal", 1), 1, 0)
                .outputItems(item("gtlcore:world_fragments_enceladus", 1))
                .circuitMeta(31)
                .duration(200)
                .EUt(8L)
                .save(provider);

        // 4526  trinium_chemistry
        machine("fragment_world_collection", "gtceu:make_world_fragments_12")
                .inputItems(item("gtlcore:world_fragments_overworld", 1))
                .notConsumable(item("kubejs:disabled_rocket_tier_6", 1))
                .inputFluids(fluid("kubejs:cryo_fuel", 16000L))
                .chancedOutput(item("gtlcore:miracle_crystal", 1), 1, 0)
                .outputItems(item("gtlcore:world_fragments_titan", 1))
                .circuitMeta(30)
                .duration(200)
                .EUt(8L)
                .save(provider);

        // 4527  trinium_chemistry
        machine("dimensional_focus_engraving_array", "gtceu:fullerene_dust2")
                .inputItems(item("gtceu:unfolded_fullerene_dust", 1))
                .circuitMeta(30)
                .inputFluids(fluid("gtceu:euv_photoresist", 5L))
                .outputItems(item("gtceu:fullerene_dust", 1))
                .duration(100)
                .EUt(7864320L)
                .save(provider);

        // 4528  trinium_chemistry
        machine("dimensional_focus_engraving_array", "gtceu:lanthanum_embedded_fullerene_dust2")
                .inputItems(item("gtceu:lanthanum_fullerene_mix_dust", 2))
                .circuitMeta(27)
                .inputFluids(fluid("gtceu:euv_photoresist", 5L))
                .outputItems(item("gtceu:lanthanum_embedded_fullerene_dust", 2))
                .duration(80)
                .EUt(7864320L)
                .save(provider);
    }

    private static void integration_vanilla1(Consumer<FinishedRecipe> provider) {
        // 4629  integration_vanilla
        machine("lightning_processor", "kubejs:echobone")
                .inputItems(item("minecraft:bone", 1))
                .inputFluids(fluid("gtceu:echo_shard", 144L))
                .outputItems(item("kubejs:echobone", 1))
                .EUt(480L)
                .duration(400)
                .save(provider);

        // 4640  integration_vanilla
        machine("electric_blast_furnace", "gtceu:netherite_ingot")
                .inputItems(item("minecraft:netherite_scrap", 1))
                .inputItems(item("kubejs:calorite_ingot", 1))
                .outputItems(item("minecraft:netherite_ingot", 1))
                .inputFluids(fluid("gtceu:neon", 100L))
                .EUt(1920L)
                .duration(800)
                .blastFurnaceTemp(6470)
                .save(provider);
    }

    private static void integration_space1(Consumer<FinishedRecipe> provider) {
        // 4650  integration_space
        machine("assembler", "kubejs:disabled_rocket_tier_1")
                .inputItems(item("gtceu:steel_frame", 1))
                .inputItems(item("gtceu:stainless_steel_plate", 12))
                .inputItems(item("gtceu:double_aluminium_plate", 4))
                .inputItems(item("gtceu:hv_electric_motor", 1))
                .inputItems(item("gtceu:hv_electric_pump", 4))
                .inputItems(item("gtceu:hv_fluid_regulator", 1))
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("gtceu:circuits/ev")), 16)
                .inputFluids(fluid("gtceu:soldering_alloy", 576L))
                .outputItems(item("kubejs:disabled_rocket_tier_1", 1))
                .duration(1200)
                .EUt(480L)
                .save(provider);

        // 4651  integration_space
        machine("lightning_processor", "kubejs:ice_shard")
                .inputItems(item("minecraft:blue_ice", 1))
                .outputItems(item("kubejs:ice_shard", 1))
                .EUt(30L)
                .duration(200)
                .save(provider);

        // 4652  integration_space
        machine("incubator", "kubejs:glacio_spirit_starter")
                .inputItems(item("gtceu:celestine_dust", 16))
                .inputItems(item("kubejs:essence", 1))
                .inputItems(item("kubejs:ice_shard", 9))
                .inputFluids(fluid("gtceu:ice", 900L))
                .outputItems(item("kubejs:glacio_spirit", 1))
                .EUt(30720L)
                .duration(2000)
                .save(provider);

        // 4653  integration_space
        machine("void_miner", "kubejs:ostrum_ore")
                .notConsumable(item("kubejs:overworld_data", 1))
                .circuitMeta(23)
                .inputFluids(fluid("gtceu:drilling_fluid", 1000L))
                .inputFluids(fluid("gtceu:sapphire_slurry", 20L))
                .outputItems(item("gtceu:ostrum_ore", 2))
                .EUt(1920L)
                .duration(200)
                .save(provider);

        // 4654  integration_space
        machine("void_miner", "kubejs:calorite_ore")
                .notConsumable(item("kubejs:overworld_data", 1))
                .circuitMeta(24)
                .inputFluids(fluid("gtceu:drilling_fluid", 1000L))
                .inputFluids(fluid("gtceu:sapphire_slurry", 20L))
                .outputItems(item("gtceu:calorite_ore", 2))
                .EUt(7680L)
                .duration(200)
                .save(provider);

        // 4655  integration_space
        machine("void_miner", "kubejs:desh_ore")
                .notConsumable(item("kubejs:overworld_data", 1))
                .circuitMeta(25)
                .inputFluids(fluid("gtceu:drilling_fluid", 1000L))
                .inputFluids(fluid("gtceu:sapphire_slurry", 20L))
                .outputItems(item("gtceu:desh_ore", 2))
                .EUt(1920L)
                .duration(200)
                .save(provider);

        // 4656  integration_space
        machine("electric_blast_furnace", "kubejs:desh_ingot")
                .inputItems(item("gtceu:desh_dust", 1))
                .inputItems(item("gtceu:rhodium_dust", 1))
                .inputFluids(fluid("gtceu:bismuth_bronze", 144L))
                .outputItems(item("kubejs:desh_ingot", 1))
                .EUt(1920L)
                .duration(1600)
                .blastFurnaceTemp(4300)
                .save(provider);

        // 4657  integration_space
        machine("compressor", "kubejs:desh_plate")
                .inputItems(item("kubejs:desh_ingot", 9))
                .outputItems(item("kubejs:desh_plate", 1))
                .EUt(1920L)
                .duration(200)
                .save(provider);

        // 4658  integration_space
        machine("electric_blast_furnace", "kubejs:ostrum_ingot")
                .inputItems(item("gtceu:ostrum_dust", 1))
                .inputItems(item("gtceu:titanium_carbide_dust", 1))
                .inputFluids(fluid("gtceu:samarium_iron_arsenic_oxide", 144L))
                .outputItems(item("kubejs:ostrum_ingot", 1))
                .EUt(1920L)
                .duration(2400)
                .blastFurnaceTemp(5200)
                .save(provider);

        // 4659  integration_space
        machine("alloy_smelter", "kubejs:calorite_ingot")
                .inputItems(item("gtceu:naquadah_ingot", 1))
                .inputItems(item("gtceu:calorite_dust", 1))
                .outputItems(item("kubejs:calorite_ingot", 1))
                .EUt(30720L)
                .duration(1200)
                .save(provider);

        // 4660  integration_space
        machine("compressor", "kubejs:calorite_plate")
                .inputItems(item("kubejs:calorite_ingot", 9))
                .outputItems(item("kubejs:calorite_plate", 1))
                .EUt(7680L)
                .duration(200)
                .save(provider);

        // 4661  integration_space
        machine("incubator", "kubejs:aeronos_cap")
                .inputItems(item("minecraft:brown_mushroom", 1))
                .inputItems(item("kubejs:essence", 1))
                .inputFluids(fluid("gtceu:biomass", 1000L))
                .outputItems(item("kubejs:aeronos_cap", 8))
                .EUt(1920L)
                .duration(200)
                .save(provider);
    }

    private static void integration_space2(Consumer<FinishedRecipe> provider) {
        // 4662  integration_space
        machine("electric_blast_furnace", "kubejs:space_iron_plate")
                .inputItems(item("gtceu:conductive_alloy_block", 1))
                .inputItems(item("gtceu:double_wrought_iron_plate", 1))
                .inputItems(item("gtceu:wrought_iron_dust", 16))
                .inputFluids(fluid("gtceu:iron", 1296L))
                .outputItems(item("kubejs:space_iron_plate", 1))
                .chancedOutput(item("gtceu:steel_ingot", 1), 5000, 0)
                .outputFluids(fluid("gtceu:wrought_iron", 864L))
                .EUt(480L)
                .duration(800)
                .blastFurnaceTemp(2400)
                .save(provider);

        // 4663  integration_space
        machine("electric_blast_furnace", "kubejs:space_steel_plate")
                .inputItems(item("gtceu:magnetic_steel_block", 1))
                .inputItems(item("kubejs:space_iron_plate", 1))
                .inputItems(item("gtceu:damascus_steel_dust", 16))
                .inputFluids(fluid("gtceu:titanium", 1296L))
                .outputItems(item("kubejs:space_steel_plate", 1))
                .chancedOutput(item("gtceu:titanium_ingot", 1), 5000, 0)
                .outputFluids(fluid("gtceu:titanium", 864L))
                .EUt(480L)
                .duration(1600)
                .blastFurnaceTemp(3200)
                .save(provider);
    }

    private static void custom_materials1(Consumer<FinishedRecipe> provider) {
        // 4781  custom_raw_materials
        machine("large_chemical_reactor", "kubejs:indium_dust_from_lead_zinc")
                .inputItems(item("gtceu:lead_dust", 8))
                .inputItems(item("gtceu:zinc_dust", 8))
                .inputFluids(fluid("gtceu:sulfuric_acid", 8000L))
                .outputItems(item("gtceu:indium_dust", 1))
                .outputFluids(fluid("gtceu:lead_zinc_solution", 8000L))
                .EUt(8192L)
                .duration(200)
                .circuitMeta(4)
                .save(provider);

        // 4782  custom_raw_materials
        machine("centrifuge", "kubejs:gallium_from_sphalerite")
                .inputItems(item("gtceu:raw_sphalerite", 1))
                .outputItems(item("gtceu:gallium_dust", 1))
                .EUt(8L)
                .duration(200)
                .circuitMeta(3)
                .save(provider);

        // 4783  custom_raw_materials
        machine("centrifuge", "kubejs:arsenic_from_realgar")
                .inputItems(item("gtceu:raw_realgar", 1))
                .outputItems(item("gtceu:arsenic_dust", 1))
                .EUt(8L)
                .duration(200)
                .circuitMeta(3)
                .save(provider);

        // 4784  custom_raw_materials
        machine("centrifuge", "kubejs:manganese_from_pyrolusite")
                .inputItems(item("gtceu:raw_pyrolusite", 1))
                .outputItems(item("gtceu:manganese_dust", 1))
                .EUt(8L)
                .duration(200)
                .circuitMeta(3)
                .save(provider);

        // 4785  custom_raw_materials
        machine("centrifuge", "kubejs:phosphorus_from_tricalcium_phosphate")
                .inputItems(item("gtceu:raw_tricalcium_phosphate", 1))
                .outputItems(item("gtceu:phosphorus_dust", 1))
                .EUt(8L)
                .duration(200)
                .circuitMeta(3)
                .save(provider);

        // 4787  custom_raw_materials
        machine("chemical_reactor", "kubejs:platinum_sludge_from_cooperite")
                .inputItems(item("gtceu:cooperite_dust", 1))
                .inputFluids(fluid("gtceu:nitric_acid", 100L))
                .outputItems(item("gtceu:platinum_group_sludge_dust", 1))
                .outputFluids(fluid("gtceu:sulfuric_copper_solution", 100L))
                .EUt(30L)
                .duration(200)
                .save(provider);

        // 4788  custom_raw_materials
        machine("chemical_reactor", "kubejs:platinum_sludge_from_bornite")
                .inputItems(item("gtceu:bornite_dust", 1))
                .inputFluids(fluid("gtceu:nitric_acid", 100L))
                .outputItems(item("gtceu:platinum_group_sludge_dust", 1))
                .outputFluids(fluid("gtceu:sulfuric_copper_solution", 100L))
                .EUt(30L)
                .duration(200)
                .save(provider);

        // 4789  custom_raw_materials
        machine("chemical_reactor", "kubejs:uranium_sulfate_from_uraninite")
                .inputItems(item("gtceu:uraninite_dust", 1))
                .inputFluids(fluid("gtceu:sulfuric_acid", 1000L))
                .outputFluids(fluid("gtceu:uranium_sulfate_waste_solution", 1000L))
                .EUt(2048L)
                .duration(200)
                .circuitMeta(24)
                .save(provider);

        // 4790  custom_raw_materials
        machine("chemical_reactor", "kubejs:boron_fluoride_synthesis")
                .inputItems(item("gtceu:boron_dust", 1))
                .inputFluids(fluid("gtceu:fluorine", 100L))
                .outputFluids(fluid("gtceu:boron_fluoride", 1000L))
                .duration(200)
                .EUt(30L)
                .save(provider);

        // 4791  custom_raw_materials
        machine("chemical_reactor", "kubejs:trifluoroacetic_phosphate_ester_from_sodium_ethylate")
                .inputItems(item("gtceu:sodium_ethylate_dust", 1))
                .inputFluids(fluid("gtceu:hydrochloric_acid", 100L))
                .outputItems(item("gtceu:trifluoroacetic_phosphate_ester_dust", 1))
                .EUt(30L)
                .duration(200)
                .save(provider);

        // 4792  custom_raw_materials
        machine("chemical_reactor", "kubejs:actinium_radium_nitrate_from_trinium")
                .inputItems(item("gtceu:trinium_dust", 1))
                .inputFluids(fluid("gtceu:nitric_acid", 1000L))
                .outputFluids(fluid("gtceu:actinium_radium_nitrate_solution", 10L))
                .EUt(30L)
                .duration(200)
                .save(provider);

        // 4793  custom_raw_materials
        machine("mixer", "kubejs:taranium_rich_liquid_helium_from_stone_dust")
                .inputFluids(fluid("gtceu:sodium_hydroxide_solution", 1000L))
                .inputFluids(fluid("gtceu:tritium_hydride", 1000L))
                .inputItems(item("gtceu:stone_dust", 1))
                .outputFluids(fluid("gtceu:taranium_rich_liquid_helium_4", 60L))
                .duration(200)
                .EUt(30L)
                .circuitMeta(3)
                .save(provider);
    }

    private static void custom_materials2(Consumer<FinishedRecipe> provider) {
        // 4810  custom_resource_extraction
        machine("extractor", "kubejs:rubber_plate_to_rubber")
                .inputItems(item("gtceu:rubber_plate", 1))
                .outputFluids(fluid("gtceu:rubber", 144L))
                .duration(100)
                .EUt(30L)
                .save(provider);

        // 4811  custom_resource_extraction
        machine("extractor", "kubejs:seed_oil_from_tag_seeds_bulk")
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("forge:seeds")), 640)
                .outputFluids(fluid("gtceu:seed_oil", 6400L))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4900  custom_chemical_materials
        machine("chemical_reactor", "kubejs:trinium_sulfide_dust")
                .inputItems(item("gtceu:sodium_dust", 5))
                .inputFluids(fluid("gtceu:xenon_hexafluoro_enriched_naquadate", 1000L))
                .outputItems(item("gtceu:trinium_sulfide_dust", 1))
                .EUt(1920L)
                .duration(400)
                .save(provider);

        // 4901  custom_chemical_materials
        machine("chemical_bath", "kubejs:naquadria_sulfate_dust")
                .inputItems(item("gtceu:sodium_hydroxide_dust", 12))
                .inputFluids(fluid("gtceu:impure_naquadria_solution", 2000L))
                .outputItems(item("gtceu:naquadria_sulfate_dust", 1))
                .EUt(1920L)
                .duration(400)
                .save(provider);

        // 4902  custom_chemical_materials
        machine("chemical_reactor", "kubejs:hafnium_oxide_dust")
                .inputItems(item("gtceu:ammonium_chloride_dust", 6))
                .inputItems(item("gtceu:potassium_hydroxide_dust", 6))
                .inputItems(item("gtceu:hematite_dust", 15))
                .inputFluids(fluid("gtceu:sulfur_trioxide", 6000L))
                .inputFluids(fluid("gtceu:zirconiu_hafnium_oxychloride", 3000L))
                .outputItems(item("gtceu:hafnium_oxide_dust", 20))
                .EUt(1920L)
                .duration(400)
                .save(provider);

        // 4903  custom_chemical_materials
        machine("distort", "kubejs:polyimide")
                .inputItems(item("minecraft:glowstone", 1))
                .inputItems(item("gtceu:carbon_dust", 486))
                .inputFluids(fluid("gtceu:hydrogen", 256000L))
                .inputFluids(fluid("gtceu:nitrogen_dioxide", 64000L))
                .outputFluids(fluid("gtceu:polyimide", 21000L))
                .outputFluids(fluid("gtceu:hydrogen", 12800L))
                .outputFluids(fluid("gtceu:nitrogen", 6400L))
                .EUt(1966080L)
                .duration(800)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4904  custom_chemical_materials
        machine("distort", "kubejs:polyetheretherketone")
                .inputItems(item("minecraft:redstone_block", 1))
                .inputItems(item("gtceu:sodium_dust", 16))
                .inputFluids(fluid("gtceu:chlorine", 48000L))
                .inputFluids(fluid("gtceu:benzene", 16000L))
                .inputFluids(fluid("gtceu:oxygen", 60000L))
                .inputFluids(fluid("gtceu:propene", 8000L))
                .inputFluids(fluid("gtceu:nitric_acid", 8000L))
                .outputItems(item("gtceu:sodium_fluoride_dust", 32))
                .outputFluids(fluid("gtceu:polyetheretherketone", 20700L))
                .outputFluids(fluid("minecraft:water", 8000L))
                .outputFluids(fluid("gtceu:carbon_dioxide", 8000L))
                .EUt(1966080L)
                .duration(800)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4905  custom_chemical_materials
        machine("chemical_reactor", "kubejs:alumina_dust")
                .inputItems(item("gtceu:aluminium_dust", 1))
                .inputFluids(fluid("gtceu:oxygen", 1000L))
                .outputItems(item("gtceu:alumina_dust", 1))
                .EUt(1920L)
                .duration(400)
                .save(provider);

        // 4906  custom_chemical_materials
        machine("distort", "kubejs:zirconium_dust")
                .inputItems(item("gtceu:osmium_block", 1))
                .inputItems(item("gtceu:zircon_dust", 1152))
                .inputItems(item("gtceu:potassium_dust", 64))
                .inputFluids(fluid("gtceu:chlorine", 512000L))
                .inputFluids(fluid("gtceu:hydrogen", 256000L))
                .inputFluids(fluid("gtceu:sulfur_trioxide", 64000L))
                .outputItems(item("gtceu:zirconium_dust", 64))
                .outputItems(item("gtceu:hafnium_dust", 48))
                .outputItems(item("gtceu:potassium_sulfate_dust", 448))
                .outputFluids(fluid("gtceu:hydrochloric_acid", 512000L))
                .EUt(1966080L)
                .duration(800)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4907  custom_chemical_materials
        machine("distort", "kubejs:cycloparaphenylene")
                .inputItems(item("gtceu:osmium_block", 1))
                .inputItems(item("gtceu:carbon_dust", 1920))
                .inputItems(item("gtceu:iodine_dust", 64))
                .inputFluids(fluid("gtceu:hydrogen", 640000L))
                .inputFluids(fluid("gtceu:oxygen", 96000L))
                .inputFluids(fluid("gtceu:chlorine", 96000L))
                .inputFluids(fluid("gtceu:fluorine", 96000L))
                .outputFluids(fluid("gtceu:cycloparaphenylene", 32000L))
                .outputFluids(fluid("gtceu:fluorine", 4800L))
                .outputFluids(fluid("gtceu:chlorine", 3200L))
                .EUt(7864320L)
                .duration(200)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4908  custom_chemical_materials
        machine("distort", "kubejs:unfolded_fullerene_dust")
                .inputItems(item("minecraft:ender_pearl", 256))
                .inputItems(item("gtceu:carbon_dust", 3780))
                .inputFluids(fluid("gtceu:methane", 60000L))
                .inputFluids(fluid("gtceu:bromine", 60000L))
                .inputFluids(fluid("gtceu:nitrogen", 60000L))
                .outputItems(item("gtceu:unfolded_fullerene_dust", 64))
                .outputFluids(fluid("gtceu:hydrobromic_acid", 60000L))
                .EUt(7864320L)
                .duration(3200)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4909  custom_chemical_materials
        machine("distort", "kubejs:polyurethaneresin")
                .inputItems(item("minecraft:gold_block", 1))
                .inputItems(item("gtceu:tin_dust", 45))
                .inputItems(item("gtceu:carbon_dust", 64))
                .inputItems(item("gtceu:nickel_dust", 5))
                .inputItems(item("gtceu:palladium_dust", 5))
                .inputItems(item("gtceu:iron_dust", 5))
                .inputItems(item("gtceu:silicon_dust", 36))
                .inputFluids(fluid("gtceu:oxygen", 1964000L))
                .inputFluids(fluid("gtceu:hydrogen", 529000L))
                .inputFluids(fluid("gtceu:chlorine", 870000L))
                .inputFluids(fluid("gtceu:nitrogen", 45000L))
                .outputFluids(fluid("gtceu:polyurethaneresin", 45000L))
                .EUt(31457280L)
                .duration(270)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);
    }

    private static void custom_materials3(Consumer<FinishedRecipe> provider) {
        // 4910  custom_chemical_materials
        machine("distort", "kubejs:liquidcrystalkevlar")
                .inputItems(item("gtceu:rhenium_block", 5))
                .inputItems(item("gtceu:annealed_copper_block", 1))
                .inputItems(item("gtceu:carbon_dust", 64))
                .inputItems(item("gtceu:calcium_dust", 2))
                .inputFluids(fluid("gtceu:hydrogen", 100000L))
                .inputFluids(fluid("gtceu:chlorine", 16000L))
                .inputFluids(fluid("gtceu:oxygen", 18000L))
                .inputFluids(fluid("gtceu:nitrogen", 18000L))
                .outputFluids(fluid("gtceu:liquidcrystalkevlar", 45000L))
                .EUt(31457280L)
                .duration(400)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4912  custom_advanced_materials
        machine("distort", "kubejs:hexanitrohexaaxaisowurtzitane_dust")
                .inputItems(item("gtceu:orichalcum_block", 5))
                .inputItems(item("gtceu:gravi_star", 16))
                .inputItems(item("gtceu:silica_gel_dust", 191))
                .inputItems(item("gtceu:succinic_acid_dust", 76))
                .inputItems(item("gtceu:activated_carbon_dust", 144))
                .inputItems(item("gtceu:sodium_dust", 216))
                .inputItems(item("gtceu:boron_trioxide_dust", 47))
                .inputItems(item("gtceu:potassium_carbonate_dust", 39))
                .inputItems(item("gtceu:barium_chloride_dust", 101))
                .inputFluids(fluid("gtceu:hydrogen", 470000L))
                .inputFluids(fluid("gtceu:hydrofluoric_acid", 12000L))
                .inputFluids(fluid("gtceu:methanol", 62000L))
                .inputFluids(fluid("gtceu:nitric_acid", 15000L))
                .inputFluids(fluid("gtceu:ammonia", 39000L))
                .inputFluids(fluid("gtceu:glyoxal", 47000L))
                .inputFluids(fluid("gtceu:oxygen_plasma", 11000L))
                .inputFluids(fluid("gtceu:acetic_anhydride", 9000L))
                .inputFluids(fluid("gtceu:nitrogen_plasma", 7000L))
                .outputItems(item("gtceu:hexanitrohexaaxaisowurtzitane_dust", 288))
                .EUt(31457280L)
                .duration(5120)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4913  custom_advanced_materials
        machine("lightning_processor", "kubejs:naquadah_contain_rare_earth_fluoride_dust")
                .inputItems(item("gtceu:alunite_dust", 1))
                .inputFluids(fluid("gtceu:rare_earth_chlorides", 60000L))
                .inputFluids(fluid("gtceu:hydrofluoric_acid", 2000L))
                .outputItems(item("gtceu:naquadah_contain_rare_earth_fluoride_dust", 1))
                .outputFluids(fluid("gtceu:hydrochloric_acid", 2000L))
                .EUt(491520L)
                .duration(400)
                .save(provider);

        // 4914  custom_advanced_materials
        machine("distort", "kubejs:fullerene_polymer_matrix_pulp_dust")
                .inputItems(item("gtceu:fullerene_dust", 16))
                .inputItems(item("gtceu:palladium_dust", 8))
                .inputFluids(fluid("gtceu:nitrogen", 15000L))
                .inputFluids(fluid("gtceu:hydrogen", 73000L))
                .inputFluids(fluid("gtceu:oxygen", 13000L))
                .outputItems(item("gtceu:fullerene_polymer_matrix_pulp_dust", 1))
                .EUt(1966080L)
                .duration(400)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4926  custom_aromatic_mixture
        machine("distort", "kubejs:polycyclic_aromatic_mixture_dust")
                .inputItems(item("gtceu:magnesium_dust", 16))
                .inputItems(item("gtceu:carbon_dust", 141))
                .inputItems(item("gtceu:quicklime_dust", 120))
                .inputFluids(fluid("gtceu:oxygen", 8000L))
                .inputFluids(fluid("gtceu:chlorine", 68000L))
                .inputFluids(fluid("gtceu:methanol", 16000L))
                .inputFluids(fluid("gtceu:naphthalene", 12000L))
                .inputFluids(fluid("gtceu:propene", 4000L))
                .inputFluids(fluid("minecraft:water", 24000L))
                .outputItems(item("gtceu:polycyclic_aromatic_mixture_dust", 12))
                .outputFluids(fluid("gtceu:hydrogen", 4000L))
                .outputFluids(fluid("gtceu:acetone", 4000L))
                .EUt(125829120L)
                .duration(800)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4927  custom_cosmic_superconductor
        machine("distort", "kubejs:cosmic_superconductor")
                .inputItems(item("gtceu:phosphorus_dust", 1))
                .inputItems(item("gtceu:sulfur_dust", 18))
                .inputItems(item("gtceu:sodium_dust", 6))
                .inputItems(item("gtceu:thallium_dust", 1))
                .inputItems(item("gtceu:rhenium_chloride_dust", 6))
                .inputItems(item("gtceu:hassium_chloride_dust", 5))
                .inputItems(item("gtceu:atinium_hydride_dust", 36))
                .inputItems(item("gtceu:charged_caesium_cerium_cobalt_indium_dust", 14))
                .inputFluids(fluid("gtceu:chlorine", 34000L))
                .inputFluids(fluid("gtceu:fluorine", 3000L))
                .inputFluids(fluid("gtceu:ethylene", 12000L))
                .inputFluids(fluid("gtceu:oxygen", 46000L))
                .inputFluids(fluid("gtceu:hydrogen", 102000L))
                .inputFluids(fluid("gtceu:uu_matter", 2000L))
                .inputFluids(fluid("gtceu:quark_gluon_plasma", 17000L))
                .inputFluids(fluid("gtceu:benzene", 3000L))
                .inputFluids(fluid("gtceu:acetone", 6000L))
                .outputFluids(fluid("gtceu:cosmic_superconductor", 10000L))
                .EUt(125829120L)
                .duration(4000)
                .blastFurnaceTemp(1800)
                .cleanroom(GTLCleanroomType.LAW_CLEANROOM)
                .save(provider);

        // 4929  custom_francium
        machine("distort", "kubejs:francium_dust")
                .inputItems(item("gtceu:trinium_dust", 1))
                .inputFluids(fluid("gtceu:nitric_acid", 1000L))
                .outputItems(item("gtceu:francium_dust", 1))
                .EUt(31457280L)
                .duration(800)
                .blastFurnaceTemp(1800)
                .save(provider);

        // 4995  custom_heavy_residues
        machine("centrifuge", "kubejs:heavy_paramagnetic_residues_input")
                .inputItems(item("gtceu:heavy_paramagnetic_residues_dust", 30))
                .outputItems(item("gtceu:thorium_dust", 1))
                .outputItems(item("gtceu:uranium_235_dust", 1))
                .outputItems(item("gtceu:tungsten_dust", 1))
                .outputItems(item("gtceu:hafnium_dust", 1))
                .outputItems(item("gtceu:tantalum_dust", 1))
                .outputItems(item("gtceu:thallium_dust", 1))
                .EUt(30L)
                .duration(800)
                .save(provider);

        // 4996  custom_self_healing_adhesive
        machine("qft", "kubejs:hyper_stable_self_healing_adhesive")
                .inputItems(item("gtceu:uruium_nanoswarm", 1))
                .inputItems(item("gtceu:activated_carbon_dust", 64))
                .inputItems(item("gtceu:bismuth_dust", 64))
                .inputFluids(fluid("gtceu:oxygen", 20000L))
                .inputFluids(fluid("gtceu:hydrogen", 20000L))
                .outputItems(item("kubejs:hyper_stable_self_healing_adhesive", 4))
                .EUt(8053063680L)
                .duration(20)
                .save(provider);

        // 4997  custom_black_body_material
        machine("qft", "kubejs:black_body_naquadria_supersolid")
                .inputItems(item("gtceu:uruium_nanoswarm", 1))
                .inputItems(item("gtceu:naquadria_dust", 64))
                .inputItems(item("gtceu:magnesium_dust", 64))
                .inputFluids(fluid("gtceu:phosphoric_acid", 20000L))
                .inputFluids(fluid("gtceu:sulfuric_acid", 20000L))
                .outputItems(item("kubejs:black_body_naquadria_supersolid", 4))
                .EUt(8053063680L)
                .duration(20)
                .save(provider);
    }

    private static void custom_components1(Consumer<FinishedRecipe> provider) {
        // 4794  custom_component_shortcuts
        machine("assembler", "kubejs:temporal_matter_synthesis")
                .inputItems(item("kubejs:kinetic_matter", 1))
                .inputItems(item("kubejs:corporeal_matter", 1))
                .inputItems(item("gtceu:tritanium_block", 1))
                .outputItems(item("kubejs:temporal_matter", 1))
                .duration(1200)
                .EUt(536870912L)
                .circuitMeta(24)
                .save(provider);

        // 4795  custom_component_shortcuts
        machine("forming_press", "kubejs:copper_credit_press")
                .inputItems(item("minecraft:copper_ingot", 1))
                .outputItems(item("gtceu:copper_credit", 1))
                .duration(200)
                .EUt(30L)
                .circuitMeta(5)
                .save(provider);

        // 4796  custom_component_shortcuts
        machine("assembler", "kubejs:infinity_input_dual_hatch")
                .inputItems(item("gtladditions:me_super_pattern_buffer", 1))
                .outputItems(item("gtladditions:infinity_input_dual_hatch", 1))
                .duration(200)
                .EUt(30L)
                .circuitMeta(32)
                .save(provider);

        // 4797  custom_component_shortcuts
        machine("assembler", "kubejs:laser_low_red_garnet")
                .inputItems(item("gtceu:red_garnet_rod", 1))
                .inputItems(item("kubejs:highly_reflective_mirror", 1))
                .inputItems(item("kubejs:smd_diode_optical", 1))
                .outputItems(item("kubejs:low_frequency_laser", 1))
                .EUt(524288L)
                .duration(600)
                .circuitMeta(1)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4798  custom_component_shortcuts
        machine("assembler", "kubejs:laser_medium_lazurite")
                .inputItems(item("gtceu:lazurite_rod", 1))
                .inputItems(item("kubejs:highly_reflective_mirror", 1))
                .inputItems(item("kubejs:smd_diode_optical", 1))
                .outputItems(item("kubejs:medium_frequency_laser", 1))
                .EUt(524288L)
                .duration(600)
                .circuitMeta(2)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4799  custom_component_shortcuts
        machine("assembler", "kubejs:laser_high_amethyst")
                .inputItems(item("gtceu:amethyst_rod", 1))
                .inputItems(item("kubejs:highly_reflective_mirror", 1))
                .inputItems(item("kubejs:smd_diode_optical", 1))
                .outputItems(item("kubejs:high_frequency_laser", 1))
                .EUt(524288L)
                .duration(600)
                .circuitMeta(3)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4885  custom_adaptive_hatch
        machine("assembler", "kubejs:adaptive_net_parallel_hatch")
                .inputItems(item("gtceu:iv_parallel_hatch", 1))
                .inputItems(item("gtceu:iv_sensor", 4))
                .inputItems(item("gtmthings:wireless_energy_interface", 1))
                .inputItems(item("gtceu:hssg_coil_block", 1))
                .inputFluids(fluid("gtceu:soldering_alloy", 576L))
                .outputItems(item("gtmadvancedhatch:adaptive_net_parallel_hatch", 1))
                .EUt(7680L)
                .duration(400)
                .save(provider);
    }

    private static void custom_space1(Consumer<FinishedRecipe> provider) {
        // 4807  custom_world_data
        machine("assembler", "kubejs:overworld_data_from_assembler")
                .inputItems(item("gtlcore:world_fragments_overworld", 64))
                .inputItems(item("gtceu:stone_dust", 64))
                .inputFluids(fluid("gtceu:pcb_coolant", 1000L))
                .outputItems(item("kubejs:overworld_data", 1))
                .EUt(2048L)
                .duration(600)
                .circuitMeta(1)
                .save(provider);

        // 4808  custom_world_data
        machine("assembler", "kubejs:nether_data_from_assembler")
                .inputItems(item("gtlcore:world_fragments_nether", 64))
                .inputItems(item("gtceu:netherrack_dust", 64))
                .inputFluids(fluid("gtceu:pcb_coolant", 1000L))
                .outputItems(item("kubejs:nether_data", 1))
                .EUt(2048L)
                .duration(600)
                .circuitMeta(2)
                .save(provider);

        // 4809  custom_world_data
        machine("assembler", "kubejs:end_data_from_assembler")
                .inputItems(item("gtlcore:world_fragments_end", 64))
                .inputItems(item("gtceu:endstone_dust", 64))
                .inputFluids(fluid("gtceu:pcb_coolant", 1000L))
                .outputItems(item("kubejs:end_data", 1))
                .EUt(32768L)
                .duration(600)
                .circuitMeta(3)
                .save(provider);

        // 4886  custom_barnarda_data
        machine("assembler", "gtladditions:barnarda_data")
                .inputItems(item("gtlcore:world_fragments_barnarda", 64))
                .inputItems(item("kubejs:barnarda_log", 64))
                .inputItems(item("kubejs:barnarda_leaves", 64))
                .outputItems(item("gtladditions:barnarda_data", 1))
                .EUt(2048L)
                .duration(4000)
                .save(provider);
    }

    private static void custom_fishbig1(Consumer<FinishedRecipe> provider) {
        // 4814  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_custom")
                .chancedInput(item("expatternprovider:fishbig", 1), 7500, 0)
                .inputItems(item("gtlcore:compressed_pufferfish", 32))
                .inputItems(item("gtlcore:super_glue", 16))
                .inputItems(item("gtlcore:super_glue", 8))
                .inputItems(item("kubejs:fishbig_fabric", 15))
                .inputItems(item("kubejs:fishbig_frame", 3))
                .inputItems(item("kubejs:fishbig_hade", 1))
                .inputItems(item("kubejs:fishbig_hair", 1))
                .inputItems(item("kubejs:fishbig_lhand", 1))
                .inputItems(item("kubejs:fishbig_rhand", 1))
                .inputItems(item("kubejs:fishbig_rleg", 1))
                .inputItems(item("kubejs:fishbig_lleg", 1))
                .inputItems(item("kubejs:fishbig_body", 1))
                .inputFluids(fluid("gtceu:miracle_gas", 240000000L))
                .inputFluids(fluid("gtceu:uu_matter", 2147483646L))
                .outputItems(item("expatternprovider:fishbig", 2))
                .EUt(263882790666240L)
                .duration(288000)
                .stationResearch(research -> research.researchStack(item("ae2:controller", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);

        // 4815  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_hade_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .inputItems(item("gtceu:double_cosmic_plate", 64))
                .inputItems(item("gtceu:double_cosmic_plate", 64))
                .inputItems(item("gtceu:double_cosmic_plate", 64))
                .inputItems(item("gtceu:double_cosmic_plate", 48))
                .inputItems(item("kubejs:fishbig_frame", 48))
                .inputItems(item("gtceu:create_computation", 48))
                .inputItems(item("gtlcore:max_sensor", 64))
                .inputItems(item("gtlcore:max_sensor", 32))
                .inputFluids(fluid("gtceu:transcendentmetal", 13824L))
                .outputItems(item("kubejs:fishbig_hade", 1))
                .EUt(131941395333120L)
                .duration(200)
                .stationResearch(research -> research.researchStack(item("minecraft:barrier", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);

        // 4816  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_hair_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .inputItems(item("gtlcore:infinity_glass", 48))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_frame", 48))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 32))
                .inputFluids(fluid("gtceu:eternity", 13824L))
                .outputItems(item("kubejs:fishbig_hair", 1))
                .EUt(131941395333120L)
                .duration(200)
                .stationResearch(research -> research.researchStack(item("minecraft:end_portal_frame", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);

        // 4817  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_body_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .inputItems(item("gtceu:create_aggregation", 48))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_frame", 64))
                .inputItems(item("kubejs:fishbig_frame", 32))
                .inputItems(item("kubejs:fishbig_fabric", 32))
                .inputFluids(fluid("gtceu:eternity", 13824L))
                .outputItems(item("kubejs:fishbig_body", 1))
                .EUt(131941395333120L)
                .duration(200)
                .stationResearch(research -> research.researchStack(item("minecraft:structure_void", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);

        // 4818  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_lhand_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .inputItems(item("gtceu:creative_data_access_hatch", 3))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_frame", 48))
                .inputItems(item("gtlcore:component_assembly_line_casing_max", 48))
                .inputItems(item("kubejs:fishbig_fabric", 32))
                .inputFluids(fluid("gtceu:eternity", 13824L))
                .outputItems(item("kubejs:fishbig_lhand", 1))
                .EUt(131941395333120L)
                .duration(200)
                .stationResearch(research -> research.researchStack(item("minecraft:jigsaw", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);

        // 4819  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_rhand_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .inputItems(item("gtmthings:creative_laser_hatch", 3))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_frame", 48))
                .inputItems(item("gtlcore:component_assembly_line_casing_max", 48))
                .inputItems(item("kubejs:fishbig_fabric", 32))
                .inputFluids(fluid("gtceu:eternity", 13824L))
                .outputItems(item("kubejs:fishbig_rhand", 1))
                .EUt(131941395333120L)
                .duration(200)
                .stationResearch(research -> research.researchStack(item("minecraft:structure_block", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);

        // 4820  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_rleg_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .inputItems(item("gtmthings:creative_laser_hatch", 3))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_frame", 48))
                .inputItems(item("gtceu:max_buffer", 48))
                .inputItems(item("kubejs:fishbig_fabric", 32))
                .inputFluids(fluid("gtceu:eternity", 13824L))
                .outputItems(item("kubejs:fishbig_rleg", 1))
                .EUt(131941395333120L)
                .duration(200)
                .stationResearch(research -> research.researchStack(item("minecraft:command_block_minecart", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);

        // 4821  custom_fishbig_research
        machine("suprachronal_assembly_line", "greythings:fishbig_lleg_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .inputItems(item("gtceu:creative_data_access_hatch", 3))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_fabric", 64))
                .inputItems(item("kubejs:fishbig_frame", 48))
                .inputItems(item("gtceu:max_buffer", 48))
                .inputItems(item("kubejs:fishbig_fabric", 32))
                .inputFluids(fluid("gtceu:eternity", 13824L))
                .outputItems(item("kubejs:fishbig_lleg", 1))
                .EUt(131941395333120L)
                .duration(200)
                .stationResearch(research -> research.researchStack(item("minecraft:debug_stick", 1)).dataStack(item("gtceu:data_module", 1)).EUt(2013265920).CWUt(524288))
                .save(provider);
    }

    private static void custom_crystals1(Consumer<FinishedRecipe> provider) {
        // 4822  custom_world_crystals
        machine("qft", "greythings:treasures_crystal_1_custom")
                .notConsumable(item("kubejs:heartofthesmogus", 1))
                .chancedInput(item("gtlcore:treasures_crystal", 1), 2500, 0)
                .inputItems(item("gtlcore:world_fragments_overworld", 16))
                .inputItems(item("gtlcore:world_fragments_nether", 16))
                .inputItems(item("gtlcore:world_fragments_end", 16))
                .inputItems(item("gtlcore:world_fragments_reactor", 16))
                .inputItems(item("gtlcore:world_fragments_moon", 16))
                .inputItems(item("gtlcore:world_fragments_mars", 16))
                .inputItems(item("gtlcore:world_fragments_venus", 16))
                .inputItems(item("gtlcore:world_fragments_mercury", 16))
                .inputItems(item("gtlcore:world_fragments_ceres", 16))
                .inputItems(item("gtlcore:world_fragments_io", 16))
                .inputItems(item("gtlcore:world_fragments_ganymede", 16))
                .inputItems(item("gtlcore:world_fragments_pluto", 16))
                .inputItems(item("gtlcore:world_fragments_enceladus", 16))
                .inputItems(item("gtlcore:world_fragments_titan", 16))
                .inputItems(item("gtlcore:world_fragments_glacio", 16))
                .inputItems(item("gtlcore:world_fragments_barnarda", 16))
                .inputFluids(fluid("gtceu:uu_matter", 100000000L))
                .inputFluids(fluid("gtceu:eternity", 250000L))
                .inputFluids(fluid("gtceu:magmatter", 250000L))
                .outputItems(item("gtlcore:treasures_crystal", 8))
                .EUt(2061584302080L)
                .duration(200)
                .save(provider);

        // 4823  custom_world_crystals
        machine("qft", "greythings:treasures_crystal_0_custom")
                .notConsumable(item("gtlcore:super_glue", 8))
                .chancedInput(item("gtlcore:treasures_crystal", 1), 7500, 0)
                .inputItems(item("gtlcore:world_fragments_overworld", 64))
                .inputItems(item("gtlcore:world_fragments_nether", 64))
                .inputItems(item("gtlcore:world_fragments_end", 64))
                .inputItems(item("gtlcore:world_fragments_reactor", 64))
                .inputItems(item("gtlcore:world_fragments_moon", 64))
                .inputItems(item("gtlcore:world_fragments_mars", 64))
                .inputItems(item("gtlcore:world_fragments_venus", 64))
                .inputItems(item("gtlcore:world_fragments_mercury", 64))
                .inputItems(item("gtlcore:world_fragments_ceres", 64))
                .inputItems(item("gtlcore:world_fragments_io", 64))
                .inputItems(item("gtlcore:world_fragments_ganymede", 64))
                .inputItems(item("gtlcore:world_fragments_pluto", 64))
                .inputItems(item("gtlcore:world_fragments_enceladus", 64))
                .inputItems(item("gtlcore:world_fragments_titan", 64))
                .inputItems(item("gtlcore:world_fragments_glacio", 64))
                .inputItems(item("gtlcore:world_fragments_barnarda", 64))
                .inputFluids(fluid("gtceu:uu_matter", 100000000L))
                .inputFluids(fluid("gtceu:eternity", 2500000L))
                .inputFluids(fluid("gtceu:magmatter", 2500000L))
                .outputItems(item("gtlcore:treasures_crystal", 2))
                .EUt(2061584302080L)
                .duration(200)
                .save(provider);

        // 4824  custom_world_crystals
        machine("qft", "greythings:mining_crystal_0_custom")
                .notConsumable(item("gtlcore:super_glue", 8))
                .chancedInput(item("gtlcore:mining_crystal", 1), 7500, 0)
                .inputItems(item("gtlcore:world_fragments_overworld", 64))
                .inputItems(item("gtlcore:world_fragments_nether", 64))
                .inputItems(item("gtlcore:world_fragments_end", 64))
                .inputItems(item("gtlcore:world_fragments_reactor", 64))
                .inputItems(item("gtlcore:world_fragments_moon", 64))
                .inputItems(item("gtlcore:world_fragments_mars", 64))
                .inputItems(item("gtlcore:world_fragments_venus", 64))
                .inputItems(item("gtlcore:world_fragments_mercury", 64))
                .inputItems(item("gtlcore:world_fragments_ceres", 64))
                .inputItems(item("gtlcore:world_fragments_io", 64))
                .inputItems(item("gtlcore:world_fragments_ganymede", 64))
                .inputItems(item("gtlcore:world_fragments_pluto", 64))
                .inputItems(item("gtlcore:world_fragments_enceladus", 64))
                .inputItems(item("gtlcore:world_fragments_titan", 64))
                .inputItems(item("gtlcore:world_fragments_glacio", 64))
                .inputItems(item("gtlcore:world_fragments_barnarda", 64))
                .inputFluids(fluid("gtceu:uu_matter", 100000000L))
                .inputFluids(fluid("gtceu:eternity", 2500000L))
                .inputFluids(fluid("gtceu:magmatter", 2500000L))
                .outputItems(item("gtlcore:mining_crystal", 2))
                .EUt(2061584302080L)
                .duration(200)
                .save(provider);

        // 4825  custom_world_crystals
        machine("qft", "greythings:mining_crystal_1_custom")
                .notConsumable(item("gtlcore:ultimate_tea", 1))
                .chancedInput(item("gtlcore:mining_crystal", 1), 2500, 0)
                .inputItems(item("gtlcore:world_fragments_overworld", 16))
                .inputItems(item("gtlcore:world_fragments_nether", 16))
                .inputItems(item("gtlcore:world_fragments_end", 16))
                .inputItems(item("gtlcore:world_fragments_reactor", 16))
                .inputItems(item("gtlcore:world_fragments_moon", 16))
                .inputItems(item("gtlcore:world_fragments_mars", 16))
                .inputItems(item("gtlcore:world_fragments_venus", 16))
                .inputItems(item("gtlcore:world_fragments_mercury", 16))
                .inputItems(item("gtlcore:world_fragments_ceres", 16))
                .inputItems(item("gtlcore:world_fragments_io", 16))
                .inputItems(item("gtlcore:world_fragments_ganymede", 16))
                .inputItems(item("gtlcore:world_fragments_pluto", 16))
                .inputItems(item("gtlcore:world_fragments_enceladus", 16))
                .inputItems(item("gtlcore:world_fragments_titan", 16))
                .inputItems(item("gtlcore:world_fragments_glacio", 16))
                .inputItems(item("gtlcore:world_fragments_barnarda", 16))
                .inputFluids(fluid("gtceu:uu_matter", 100000000L))
                .inputFluids(fluid("gtceu:eternity", 250000L))
                .inputFluids(fluid("gtceu:magmatter", 250000L))
                .outputItems(item("gtlcore:mining_crystal", 8))
                .EUt(2061584302080L)
                .duration(200)
                .save(provider);
    }

    private static void custom_storage1(Consumer<FinishedRecipe> provider) {
        // 4826  custom_portable_cells
        machine("assembler", "greythings:super_portable_item_storage_cell_custom")
                .inputItems(item("gtceu:bronze_crate", 64))
                .outputItems(item("gtlcore:super_portable_item_storage_cell", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4827  custom_portable_cells
        machine("assembler", "greythings:super_portable_fluid_storage_cell_custom")
                .inputItems(item("gtceu:bronze_drum", 64))
                .outputItems(item("gtlcore:super_portable_fluid_storage_cell", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4864  custom_point_tunnels
        machine("assembler", "greythings:redstone_p2p_tunnel")
                .notConsumable(item("ae2:redstone_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("ae2:redstone_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4865  custom_point_tunnels
        machine("assembler", "greythings:redstone_multi_p2p_tunnel")
                .notConsumable(item("mae2:redstone_multi_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 2))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:redstone_multi_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4866  custom_point_tunnels
        machine("assembler", "greythings:item_p2p_tunnel")
                .notConsumable(item("ae2:item_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("ae2:item_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4867  custom_point_tunnels
        machine("assembler", "greythings:item_multi_p2p_tunnel")
                .notConsumable(item("mae2:item_multi_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 2))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:item_multi_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4868  custom_point_tunnels
        machine("assembler", "greythings:fluid_p2p_tunnel")
                .notConsumable(item("ae2:fluid_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("ae2:fluid_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4869  custom_point_tunnels
        machine("assembler", "greythings:fluid_multi_p2p_tunnel")
                .notConsumable(item("mae2:fluid_multi_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 2))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:fluid_multi_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4870  custom_point_tunnels
        machine("assembler", "greythings:fe_p2p_tunnel")
                .notConsumable(item("ae2:fe_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("ae2:fe_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4871  custom_point_tunnels
        machine("assembler", "greythings:fe_multi_p2p_tunnel")
                .notConsumable(item("mae2:fe_multi_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 2))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:fe_multi_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4872  custom_point_tunnels
        machine("assembler", "greythings:pattern_p2p_tunnel")
                .notConsumable(item("mae2:pattern_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:pattern_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4873  custom_point_tunnels
        machine("assembler", "greythings:pattern_multi_p2p_tunnel")
                .notConsumable(item("mae2:pattern_multi_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 2))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:pattern_multi_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);
    }

    private static void custom_storage2(Consumer<FinishedRecipe> provider) {
        // 4874  custom_point_tunnels
        machine("assembler", "greythings:eu_p2p_tunnel")
                .notConsumable(item("mae2:eu_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:eu_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4875  custom_point_tunnels
        machine("assembler", "greythings:eu_multi_p2p_tunnel")
                .notConsumable(item("mae2:eu_multi_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 2))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("mae2:eu_multi_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4876  custom_point_tunnels
        machine("assembler", "greythings:me_p2p_tunnel")
                .notConsumable(item("ae2:me_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("ae2:me_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4877  custom_point_tunnels
        machine("assembler", "greythings:light_p2p_tunnel")
                .notConsumable(item("ae2:light_p2p_tunnel", 1))
                .inputItems(item("minecraft:iron_ingot", 3))
                .inputItems(item("ae2:engineering_processor", 1))
                .inputItems(item("ae2:fluix_crystal", 3))
                .outputItems(item("ae2:light_p2p_tunnel", 1))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4880  custom_fast_infinity_cell
        machine("precision_assembler", "greythings:fast_infinity_cell")
                .inputItems(item("kubejs:zero_point_module_fragments", 64))
                .inputItems(item("gtlcore:item_infinity_cell", 1))
                .inputItems(item("gtlcore:fluid_infinity_cell", 1))
                .inputItems(item("kubejs:entangled_singularity", 12))
                .inputFluids(fluid("gtceu:mutated_living_solder", 1440L))
                .outputItems(item("gtlcore:fast_infinity_cell", 1))
                .EUt(7864320L)
                .duration(400)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);
    }

    private static void custom_tools1(Consumer<FinishedRecipe> provider) {
        // 4828  custom_drill_heads
        machine("assembler", "greythings:titanium_drill_head_custom")
                .circuitMeta(15)
                .inputItems(item("gtceu:titanium_plate", 4))
                .inputItems(item("gtceu:steel_plate", 4))
                .outputItems(item("gtceu:titanium_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4829  custom_drill_heads
        machine("assembler", "greythings:neutronium_drill_head_custom")
                .circuitMeta(15)
                .inputItems(item("gtceu:neutronium_plate", 4))
                .inputItems(item("gtceu:steel_plate", 4))
                .outputItems(item("gtceu:neutronium_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4830  custom_drill_heads
        machine("assembler", "greythings:ultimet_drill_head_custom")
                .circuitMeta(15)
                .inputItems(item("gtceu:ultimet_plate", 4))
                .inputItems(item("gtceu:steel_plate", 4))
                .outputItems(item("gtceu:ultimet_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4831  custom_drill_heads
        machine("assembler", "greythings:hsse_drill_head_custom")
                .circuitMeta(15)
                .inputItems(item("gtceu:hsse_plate", 4))
                .inputItems(item("gtceu:steel_plate", 4))
                .outputItems(item("gtceu:hsse_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4832  custom_drill_heads
        machine("assembler", "greythings:vibranium_drill_head_custom")
                .circuitMeta(15)
                .inputItems(item("gtceu:vibranium_plate", 4))
                .inputItems(item("gtceu:steel_plate", 4))
                .outputItems(item("gtceu:vibranium_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4833  custom_drill_heads
        machine("assembler", "greythings:naquadah_alloy_drill_head_custom")
                .circuitMeta(15)
                .inputItems(item("gtceu:naquadah_alloy_plate", 4))
                .inputItems(item("gtceu:steel_plate", 4))
                .outputItems(item("gtceu:naquadah_alloy_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4834  custom_drill_heads
        machine("assembler", "greythings:duranium_drill_head_custom")
                .circuitMeta(15)
                .inputItems(item("gtceu:duranium_plate", 4))
                .inputItems(item("gtceu:steel_plate", 4))
                .outputItems(item("gtceu:duranium_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4835  custom_drill_heads
        machine("assembler", "greythings:steel_drill_head_custom")
                .circuitMeta(16)
                .inputItems(item("gtceu:steel_plate", 8))
                .outputItems(item("gtceu:steel_drill_head", 1))
                .EUt(60L)
                .duration(200)
                .save(provider);

        // 4878  custom_tridents
        machine("assembler", "greythings:trident")
                .circuitMeta(24)
                .inputItems(item("minecraft:prismarine_shard", 16))
                .inputItems(item("gtceu:ruthenium_rod", 4))
                .inputItems(item("gtceu:double_osmium_plate", 2))
                .inputItems(item("gtceu:exquisite_diamond_gem", 1))
                .inputFluids(fluid("gtceu:glue", 1440L))
                .outputItems(item("minecraft:trident", 1))
                .EUt(1920L)
                .duration(300)
                .save(provider);

        // 4879  custom_tridents
        machine("lightning_processor", "greythings:channeling_trident")
                .inputItems(item("minecraft:trident", 1))
                .inputItems(item("minecraft:end_crystal", 4))
                .outputItems(trident())
                .EUt(1920L)
                .duration(800)
                .save(provider);
    }

    private static void custom_exotic1(Consumer<FinishedRecipe> provider) {
        // 4836  custom_exotic_items
        machine("qft", "greythings:command_block_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .notConsumable(item("kubejs:command_wand", 1))
                .inputItems(item("gtceu:magnetohydrodynamicallyconstrainedstarmatter_block", 1))
                .inputFluids(fluid("gtceu:miracle_gas", 24000L))
                .outputItems(item("minecraft:command_block", 1))
                .EUt(257698037760L)
                .duration(240)
                .dimension(new ResourceLocation("kubejs:ancient_world"))
                .save(provider);

        // 4837  custom_exotic_items
        machine("qft", "greythings:chain_command_block_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .notConsumable(item("kubejs:command_wand", 1))
                .inputItems(item("kubejs:chain_command_block_core", 1))
                .inputItems(item("kubejs:command_block_broken", 1))
                .inputFluids(fluid("gtceu:miracle_gas", 24000L))
                .outputItems(item("minecraft:chain_command_block", 1))
                .EUt(515396075520L)
                .duration(240)
                .save(provider);

        // 4838  custom_exotic_items
        machine("qft", "greythings:repeating_command_block_custom")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .notConsumable(item("kubejs:command_wand", 1))
                .inputItems(item("kubejs:repeating_command_block_core", 1))
                .inputItems(item("kubejs:chain_command_block_broken", 1))
                .inputFluids(fluid("gtceu:miracle_gas", 24000L))
                .outputItems(item("minecraft:repeating_command_block", 1))
                .EUt(515396075520L)
                .duration(240)
                .dimension(new ResourceLocation("kubejs:ancient_world"))
                .save(provider);

        // 4839  custom_exotic_items
        machine("qft", "greythings:magmatter_block")
                .notConsumable(item("expatternprovider:fishbig", 1))
                .notConsumable(item("gtlcore:compressed_pufferfish", 16))
                .inputItems(item("gtceu:magmatter_ingot", 64))
                .inputFluids(fluid("gtceu:miracle_adhesive", 10000L))
                .outputItems(item("gtceu:magmatter_block", 1))
                .EUt(257698037760L)
                .duration(240)
                .dimension(new ResourceLocation("kubejs:ancient_world"))
                .save(provider);

        // 4840  custom_exotic_items
        machine("electric_implosion_compressor", "greythings:spacetime_singularity_custom")
                .notConsumable(item("gtceu:transcendentmetal_nanoswarm", 16))
                .inputItems(item("gtceu:spacetime_ingot", 1000))
                .outputItems(singularity())
                .EUt(32212254720L)
                .duration(200)
                .addCondition(new GravityCondition(false))
                .save(provider);

        // 4841  custom_exotic_items
        machine("qft", "greythings:endest_pearl_custom")
                .inputItems(item("minecraft:end_stone", 24))
                .inputItems(item("minecraft:ender_pearl", 32))
                .inputItems(item("avaritia:neutron_ingot", 4))
                .inputItems(item("minecraft:nether_star", 1))
                .inputFluids(fluid("gtceu:uu_matter", 1000L))
                .outputItems(item("avaritia:endest_pearl", 1))
                .EUt(125829120L)
                .duration(300)
                .save(provider);

        // 4842  custom_exotic_items
        machine("qft", "greythings:cosmic_meatballs_custom")
                .notConsumable(item("gtlcore:compressed_pufferfish", 1))
                .inputItems(item("minecraft:porkchop", 1))
                .inputItems(item("minecraft:beef", 1))
                .inputItems(item("minecraft:mutton", 1))
                .inputItems(item("minecraft:cod", 1))
                .inputItems(item("minecraft:salmon", 1))
                .inputItems(item("minecraft:tropical_fish", 1))
                .inputItems(item("minecraft:pufferfish", 1))
                .inputItems(item("minecraft:rabbit", 1))
                .inputItems(item("minecraft:chicken", 1))
                .inputItems(item("minecraft:rotten_flesh", 1))
                .inputItems(item("minecraft:spider_eye", 1))
                .inputItems(item("minecraft:egg", 1))
                .inputItems(item("avaritia:neutron_nugget", 1))
                .inputFluids(fluid("gtceu:miracle_adhesive", 1000L))
                .outputItems(item("avaritia:cosmic_meatballs", 1))
                .EUt(128849018880L)
                .duration(300)
                .save(provider);

        // 4843  custom_exotic_items
        machine("dimensionally_transcendent_mixer", "greythings:miracle_adhesive_custom")
                .inputItems(item("kubejs:hyper_stable_self_healing_adhesive", 1))
                .inputFluids(fluid("gtceu:miracle_gas", 100000L))
                .outputFluids(fluid("gtceu:miracle_adhesive", 100000L))
                .EUt(8053063680L)
                .duration(300)
                .addCondition(new GravityCondition(false))
                .save(provider);

        // 4844  custom_exotic_items
        machine("qft", "greythings:neutronium_credit")
                .notConsumable(item("kubejs:suprachronal_mainframe_complex", 1))
                .notConsumable(item("gtceu:credit_casting_mold", 1))
                .inputItems(item("avaritia:neutron", 4096))
                .inputFluids(fluid("gtceu:neutronium", 589824L))
                .outputItems(item("gtceu:neutronium_credit", 1))
                .EUt(515396075520L)
                .duration(300)
                .addCondition(new GravityCondition(true))
                .save(provider);

        // 4863  custom_certificate
        machine("precision_assembler", "greythings:nan_certificate")
                .inputItems(item("gtceu:periodicium_block", 64))
                .inputItems(item("gtceu:superheavy_l_alloy_block", 64))
                .inputItems(item("gtceu:superheavy_h_alloy_block", 64))
                .inputItems(item("gtceu:copper76_dust", 576))
                .inputFluids(fluid("gtceu:ytterbium_178", 82944L))
                .inputFluids(fluid("gtceu:titanium_50", 82944L))
                .inputFluids(fluid("gtceu:uranium_235", 82944L))
                .inputFluids(fluid("gtceu:plutonium_241", 82944L))
                .outputItems(item("gtceu:nan_certificate", 1))
                .EUt(251658240L)
                .duration(20000)
                .cleanroom(GTLCleanroomType.LAW_CLEANROOM)
                .addCondition(new GravityCondition(true))
                .addCondition(new GravityCondition(false))
                .save(provider);

        // 4932  custom_cosmos_simulation
        machine("cosmos_simulation", "greythings_eoh_plus:cosmos_simulation_plus")
                .inputItems(item("kubejs:leptonic_charge", 2048))
                .outputItems(item("gtceu:white_dwarf_mtter_dust", 16384))
                .outputItems(item("gtceu:black_dwarf_mtter_dust", 16384))
                .outputItems(item("ae2:sky_dust", 131072))
                .outputItems(item("gtceu:trinium_dust", 131072))
                .outputItems(item("gtceu:plutonium_241_dust", 131072))
                .outputItems(item("gtceu:titanium_50_dust", 131072))
                .outputItems(item("gtceu:copper76_dust", 131072))
                .outputItems(item("gtceu:uranium_235_dust", 131072))
                .outputItems(item("gtceu:perditio_crystal_dust", 131072))
                .outputItems(item("gtceu:earth_crystal_dust", 131072))
                .outputItems(item("gtceu:ignis_crystal_dust", 131072))
                .outputItems(item("gtceu:tartarite_dust", 131072))
                .outputItems(item("gtceu:uruium_dust", 131072))
                .outputItems(item("gtceu:force_dust", 131072))
                .outputItems(item("gtceu:alien_algae_dust", 131072))
                .outputItems(item("gtceu:bloodstone_dust", 131072))
                .outputItems(item("minecraft:netherite_scrap", 131072))
                .outputItems(item("gtceu:purified_tengam_dust", 131072))
                .outputItems(item("gtceu:quantanium_dust", 131072))
                .outputItems(item("gtceu:bedrock_dust", 131072))
                .outputItems(item("gtceu:damascus_steel_dust", 131072))
                .outputItems(item("avaritia:neutron_pile", 131072))
                .outputItems(item("gtceu:certus_quartz_dust", 131072))
                .outputItems(item("ae2:fluix_dust", 131072))
                .duration(1200)
                .inputFluids(fluid("gtceu:cosmic_element", 1024000L))
                .save(provider);
    }

    private static void custom_singularities1(Consumer<FinishedRecipe> provider) {
        // 4845  custom_singularities
        machine("electric_implosion_compressor", "greythings:quantum_entangled_singularity_1")
                .inputItems(item("ae2:singularity", 1))
                .inputItems(item("gtceu:ender_pearl_dust", 1))
                .outputItems(item("ae2:quantum_entangled_singularity", 2))
                .EUt(491520L)
                .duration(1)
                .save(provider);

        // 4846  custom_singularities
        machine("electric_implosion_compressor", "greythings:quantum_entangled_singularity_2")
                .inputItems(item("ae2:singularity", 1))
                .inputItems(item("minecraft:ender_pearl", 1))
                .outputItems(item("ae2:quantum_entangled_singularity", 2))
                .EUt(491520L)
                .duration(1)
                .save(provider);

        // 4847  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_lafium")
                .inputItems(item("gtceu:lafium_block", 64))
                .inputItems(item("gtceu:potin_block", 64))
                .outputItems(item("kubejs:combined_singularity_0", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4848  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_enderite")
                .inputItems(item("gtceu:enderite_block", 64))
                .inputItems(item("gtceu:indium_gallium_phosphide_block", 64))
                .outputItems(item("kubejs:combined_singularity_1", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4849  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_ruthenium_trinium_americium_neutronate")
                .inputItems(item("gtceu:ruthenium_trinium_americium_neutronate_block", 64))
                .inputItems(item("gtceu:yttrium_barium_cuprate_block", 64))
                .outputItems(item("kubejs:combined_singularity_2", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4850  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_hastelloyk_243")
                .inputItems(item("gtceu:hastelloyk_243_block", 64))
                .inputItems(item("gtceu:cobalt_brass_block", 64))
                .outputItems(item("kubejs:combined_singularity_3", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4851  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_titansteel")
                .inputItems(item("gtceu:titansteel_block", 64))
                .inputItems(item("gtceu:uranium_rhodium_dinaquadide_block", 64))
                .outputItems(item("kubejs:combined_singularity_4", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4852  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_hastelloy_x")
                .inputItems(item("gtceu:hastelloy_x_block", 64))
                .inputItems(item("gtceu:red_steel_block", 64))
                .outputItems(item("kubejs:combined_singularity_5", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4853  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_highurabilityompoundteel")
                .inputItems(item("gtceu:highurabilityompoundteel_block", 64))
                .inputItems(item("gtceu:germaniumtungstennitride_block", 64))
                .outputItems(item("kubejs:combined_singularity_6", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4854  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_hsse")
                .inputItems(item("gtceu:hsse_block", 64))
                .inputItems(item("gtceu:watertight_steel_block", 64))
                .outputItems(item("kubejs:combined_singularity_7", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4855  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_pikyonium")
                .inputItems(item("gtceu:pikyonium_block", 64))
                .inputItems(item("gtceu:aluminium_bronze_block", 64))
                .outputItems(item("kubejs:combined_singularity_8", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4856  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_abyssalalloy")
                .inputItems(item("gtceu:abyssalalloy_block", 64))
                .inputItems(item("gtceu:soldering_alloy_block", 64))
                .outputItems(item("kubejs:combined_singularity_9", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);
    }

    private static void custom_singularities2(Consumer<FinishedRecipe> provider) {
        // 4857  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_black_titanium")
                .inputItems(item("gtceu:black_titanium_block", 64))
                .inputItems(item("gtceu:nickel_zinc_ferrite_block", 64))
                .outputItems(item("kubejs:combined_singularity_10", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4858  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_ultimet")
                .inputItems(item("gtceu:ultimet_block", 64))
                .inputItems(item("gtceu:hsla_steel_block", 64))
                .outputItems(item("kubejs:combined_singularity_11", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4859  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_enriched_naquadah_trinium_europium_duranide")
                .inputItems(item("gtceu:enriched_naquadah_trinium_europium_duranide_block", 64))
                .inputItems(item("gtceu:rtm_alloy_block", 64))
                .outputItems(item("kubejs:combined_singularity_12", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4860  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_blue_steel")
                .inputItems(item("gtceu:blue_steel_block", 64))
                .inputItems(item("gtceu:hastelloy_c_276_block", 64))
                .outputItems(item("kubejs:combined_singularity_13", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4861  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_cinobite")
                .inputItems(item("gtceu:cinobite_block", 64))
                .inputItems(item("gtceu:stellite_100_block", 64))
                .outputItems(item("kubejs:combined_singularity_14", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);

        // 4862  custom_singularities
        machine("electric_implosion_compressor", "greythings:combined_singularity_maraging_steel_300")
                .inputItems(item("gtceu:maraging_steel_300_block", 64))
                .inputItems(item("gtceu:grisium_block", 64))
                .outputItems(item("kubejs:combined_singularity_15", 1))
                .EUt(128849018880L)
                .duration(800)
                .save(provider);
    }

    private static void custom_machine_modes1(Consumer<FinishedRecipe> provider) {
        // 4894  custom_machine_modes
        machine("space_elevator", "kubejs:space_elevator_no_cwu")
                .circuitMeta(2)
                .duration(400)
                .CWUt(0)
                .EUt(491520L)
                .save(provider);
    }

    private static void custom_water1(Consumer<FinishedRecipe> provider) {
        // 4911  custom_purified_water
        machine("distort", "kubejs:grade_8_purified_water")
                .inputItems(item("gtceu:neutronium_dust", 12))
                .inputItems(item("gtceu:exquisite_cubic_zirconia_gem", 1))
                .inputItems(item("gtceu:activated_carbon_dust", 12))
                .notConsumable(item("gtceu:luv_fluid_regulator", 1))
                .inputFluids(fluid("minecraft:water", 1000L))
                .outputFluids(fluid("gtceu:grade_8_purified_water", 1000L))
                .EUt(1966080L)
                .duration(2000)
                .blastFurnaceTemp(12600)
                .save(provider);

        // 4924  custom_advanced_purified_water
        machine("distort", "kubejs:grade_16_purified_water")
                .inputItems(item("minecraft:blaze_powder", 1))
                .inputItems(item("minecraft:echo_shard", 1))
                .inputItems(item("gtceu:carbon_nanotubes_dust", 1))
                .inputItems(item("gtceu:degenerate_rhenium_dust", 1))
                .notConsumable(item("gtceu:uhv_fluid_regulator", 1))
                .notConsumable(item("gtceu:uev_fluid_regulator", 1))
                .notConsumable(item("gtceu:uiv_fluid_regulator", 1))
                .inputFluids(fluid("gtceu:grade_8_purified_water", 1000L))
                .outputFluids(fluid("gtceu:grade_16_purified_water", 1000L))
                .EUt(125829120L)
                .duration(800)
                .blastFurnaceTemp(1800)
                .save(provider);

        // 4998  custom_distilled_water
        machine("distillation_tower", "kubejs:distill_water_large")
                .inputFluids(fluid("minecraft:water", 100000L))
                .outputFluids(fluid("gtceu:distilled_water", 10000000L))
                .EUt(120L)
                .duration(100)
                .save(provider);
    }

    private static void custom_block_conversion1(Consumer<FinishedRecipe> provider) {
        // 4915  custom_block_conversions
        machine("chemical_reactor", "kubejs:grass_to_moss")
                .notConsumable(item("gtlcore:conversion_simulate_card", 1))
                .inputItems(item("minecraft:grass_block", 1))
                .outputItems(item("minecraft:moss_block", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);

        // 4916  custom_block_conversions
        machine("chemical_reactor", "kubejs:moss_to_sculk")
                .notConsumable(item("gtlcore:conversion_simulate_card", 1))
                .inputItems(item("minecraft:moss_block", 1))
                .outputItems(item("minecraft:sculk", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);

        // 4917  custom_block_conversions
        machine("chemical_reactor", "kubejs:oak_to_crimson")
                .notConsumable(item("gtlcore:conversion_simulate_card", 1))
                .inputItems(item("minecraft:oak_log", 1))
                .outputItems(item("minecraft:crimson_stem", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);

        // 4918  custom_block_conversions
        machine("chemical_reactor", "kubejs:birch_to_warped")
                .notConsumable(item("gtlcore:conversion_simulate_card", 1))
                .inputItems(item("minecraft:birch_log", 1))
                .outputItems(item("minecraft:warped_stem", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);

        // 4919  custom_block_conversions
        machine("chemical_reactor", "kubejs:calcium_to_bone")
                .notConsumable(item("gtlcore:conversion_simulate_card", 1))
                .inputItems(item("gtceu:calcium_block", 1))
                .outputItems(item("minecraft:bone_block", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);

        // 4920  custom_block_conversions
        machine("chemical_reactor", "kubejs:bone_to_essence")
                .notConsumable(item("gtlcore:conversion_simulate_card", 1))
                .inputItems(item("minecraft:bone_block", 1))
                .outputItems(item("kubejs:essence_block", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);

        // 4921  custom_block_conversions
        machine("chemical_reactor", "kubejs:infused_obsidian_to_draconium")
                .notConsumable(item("gtlcore:conversion_simulate_card", 1))
                .inputItems(item("kubejs:infused_obsidian", 1))
                .outputItems(item("kubejs:draconium_block_charged", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);

        // 4922  custom_dirt_fermentation
        machine("chemical_bath", "kubejs:dirt_to_grass")
                .inputItems(item("minecraft:dirt", 1))
                .inputFluids(fluid("gtceu:biomass", 10L))
                .outputItems(item("minecraft:grass_block", 1))
                .EUt(30L)
                .duration(400)
                .save(provider);

        // 5001  custom_shroomlight
        machine("chemical_reactor", "kubejs:shroomlight")
                .inputItems(item("minecraft:nether_wart_block", 1))
                .inputFluids(fluid("gtceu:biomass", 1000L))
                .outputItems(item("minecraft:shroomlight", 1))
                .EUt(120L)
                .duration(100)
                .save(provider);
    }

    private static void custom_photochemistry1(Consumer<FinishedRecipe> provider) {
        // 4923  custom_euv_photoresist
        machine("distort", "kubejs:euv_photoresist")
                .inputItems(item("gtceu:infuscolium_block", 6))
                .inputItems(item("gtceu:rhenium_dust", 30))
                .inputItems(item("gtceu:lithium_dust", 56))
                .inputItems(item("gtceu:selenium_dust", 40))
                .inputItems(item("gtceu:activated_carbon_dust", 50))
                .inputItems(item("gtceu:rutile_dust", 60))
                .inputItems(item("gtceu:quicklime_dust", 55))
                .inputFluids(fluid("gtceu:ethane", 12000L))
                .inputFluids(fluid("gtceu:chlorine", 75000L))
                .inputFluids(fluid("gtceu:photoresist", 8000L))
                .inputFluids(fluid("gtceu:hydrogen", 4700L))
                .inputFluids(fluid("gtceu:oxygen", 89000L))
                .inputFluids(fluid("gtceu:nitrogen", 40000L))
                .inputFluids(fluid("gtceu:butane", 57000L))
                .outputFluids(fluid("gtceu:euv_photoresist", 21600L))
                .EUt(31457280L)
                .duration(1280)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4925  custom_photopolymer
        machine("distort", "kubejs:photopolymer")
                .inputItems(item("gtceu:carbon_dust", 64))
                .inputItems(item("gtceu:rutile_dust", 50))
                .inputItems(item("gtceu:succinic_acid_dust", 70))
                .inputItems(item("gtceu:ice_dust", 32))
                .inputItems(item("gtceu:silver_dust", 20))
                .inputItems(item("gtceu:quicklime_dust", 25))
                .inputItems(item("gtceu:boron_dust", 40))
                .inputItems(item("gtceu:sodium_dust", 120))
                .inputFluids(fluid("gtceu:benzene", 40000L))
                .inputFluids(fluid("gtceu:bromine", 25000L))
                .inputFluids(fluid("gtceu:oxygen", 21600L))
                .inputFluids(fluid("gtceu:chlorine", 5600L))
                .inputFluids(fluid("gtceu:propene", 16000L))
                .inputFluids(fluid("gtceu:butene", 80000L))
                .outputFluids(fluid("gtceu:photopolymer", 16000L))
                .EUt(125829120L)
                .duration(2560)
                .blastFurnaceTemp(1800)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4928  custom_gamma_photoresist
        machine("distort", "kubejs:gamma_rays_photoresist")
                .inputItems(item("gtceu:flerovium_dust", 16))
                .inputItems(item("gtceu:lanthanum_dust", 16))
                .inputItems(item("gtceu:unfolded_fullerene_dust", 16))
                .inputItems(item("gtceu:holmium_dust", 16))
                .inputItems(item("gtceu:thulium_dust", 16))
                .inputItems(item("gtceu:copernicium_dust", 16))
                .inputItems(item("gtceu:astatine_dust", 16))
                .inputItems(item("gtceu:francium_dust", 16))
                .inputFluids(fluid("gtceu:euv_photoresist", 10000L))
                .inputFluids(fluid("gtceu:chlorine", 16000L))
                .inputFluids(fluid("gtceu:nitrogen", 32000L))
                .outputFluids(fluid("gtceu:gamma_rays_photoresist", 16000L))
                .EUt(125829120L)
                .duration(800)
                .blastFurnaceTemp(1800)
                .save(provider);
    }

    private static void custom_wood_processing1(Consumer<FinishedRecipe> provider) {
        // 4930  custom_wood_distillation
        machine("wood_distillation", "greythings_wood_distillation_plus:wood_distillation_plus_1")
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("minecraft:logs")), 16)
                .inputFluids(fluid("gtceu:steam", 1000L))
                .outputItems(item("gtceu:dark_ash_dust", 4))
                .outputFluids(fluid("gtceu:naphthalene", 410L))
                .outputFluids(fluid("gtceu:hydrogen_sulfide", 307L))
                .outputFluids(fluid("gtceu:creosote", 205L))
                .outputFluids(fluid("gtceu:phenol", 102L))
                .outputFluids(fluid("gtceu:carbon_dioxide", 500L))
                .outputFluids(fluid("gtceu:ammonia", 600L))
                .outputFluids(fluid("gtceu:ethylbenzene", 500L))
                .EUt(120L)
                .duration(200)
                .save(provider);

        // 4931  custom_wood_distillation
        machine("wood_distillation", "greythings_wood_distillation_plus:wood_distillation_plus_2")
                .inputItems(TagKey.create(Registries.ITEM, new ResourceLocation("minecraft:logs")), 16)
                .inputFluids(fluid("minecraft:water", 6000L))
                .outputItems(item("gtceu:fertilizer", 6))
                .outputFluids(fluid("gtceu:methane", 3300L))
                .outputFluids(fluid("gtceu:methanol", 825L))
                .outputFluids(fluid("gtceu:acetic_acid", 137L))
                .outputFluids(fluid("gtceu:ammonia", 550L))
                .outputFluids(fluid("gtceu:carbon_dioxide", 2200L))
                .outputFluids(fluid("gtceu:creosote", 560L))
                .outputFluids(fluid("gtceu:ethanol", 825L))
                .EUt(120L)
                .duration(200)
                .save(provider);
    }

    private static void custom_wireless_hatches1(Consumer<FinishedRecipe> provider) {
        // 4933  custom_wireless_hatches
        machine("assembler", "lasywireless:easier_advanced_energy_detector_cover")
                .inputItems(item("gtceu:energy_detector_cover", 1))
                .inputItems(item("gtceu:lv_sensor", 1))
                .inputFluids(fluid("gtceu:soldering_alloy", 72L))
                .outputItems(item("gtceu:advanced_energy_detector_cover", 1))
                .EUt(30L)
                .duration(100)
                .save(provider);
    }

    private static void custom_mold_recipes1(Consumer<FinishedRecipe> provider) {
        // 4934  custom_mold_recipes
        machine("dimensionally_transcendent_plasma_forge", "mold_module:fanbeishikong")
                .circuitMeta(1)
                .inputFluids(fluid("gtceu:spacetime", 144L))
                .outputItems(item("gtceu:spacetime_ingot", 1))
                .outputFluids(fluid("gtceu:dimensionallytranscendentresidue", 144L))
                .EUt(2013265920L)
                .blastFurnaceTemp(96000)
                .duration(1)
                .save(provider);

        // 4935  custom_mold_recipes
        machine("sps_crafting", "mold_module:magmatter_ingot")
                .circuitMeta(32)
                .inputItems(item("minecraft:netherite_ingot", 1))
                .inputFluids(fluid("gtceu:mana", 100000L))
                .inputFluids(fluid("gtceu:magmatter", 100L))
                .outputItems(item("gtceu:magmatter_ingot", 1))
                .EUt(4000000000L)
                .duration(1)
                .save(provider);

        // 4936  custom_mold_recipes
        machine("sps_crafting", "mold_module:magmatter_ingot_d")
                .circuitMeta(32)
                .inputItems(item("gtceu:magmatter_dust", 1))
                .inputItems(item("minecraft:netherite_ingot", 1))
                .inputFluids(fluid("gtceu:mana", 10000L))
                .inputFluids(fluid("gtceu:magmatter", 10L))
                .outputItems(item("gtceu:magmatter_ingot", 1))
                .EUt(4000000000L)
                .duration(1)
                .save(provider);

        // 4937  custom_mold_recipes
        machine("dimensionally_transcendent_plasma_forge", "mold_module:spacetime_ingot")
                .circuitMeta(32)
                .inputFluids(fluid("gtceu:spacetime", 1000L))
                .inputFluids(fluid("gtceu:raw_star_matter_plasma", 1000L))
                .outputItems(item("gtceu:spacetime_ingot", 8))
                .outputFluids(fluid("gtceu:dimensionallytranscendentresidue", 100L))
                .EUt(2013265920L)
                .blastFurnaceTemp(62000)
                .duration(1)
                .save(provider);

        // 4938  custom_mold_recipes
        machine("sps_crafting", "mold_module:attuned_tengam_ingot")
                .circuitMeta(32)
                .inputItems(item("gtceu:attuned_tengam_dust", 1))
                .inputFluids(fluid("gtceu:mana", 1000L))
                .outputItems(item("gtceu:attuned_tengam_ingot", 1))
                .EUt(31457280L)
                .duration(1)
                .save(provider);

        // 4939  custom_mold_recipes
        machine("fluid_solidifier", "mold_module:pellet_antimatter")
                .circuitMeta(31)
                .inputFluids(fluid("gtceu:antimatter", 1000L))
                .outputItems(item("kubejs:pellet_antimatter", 1))
                .EUt(491520L)
                .duration(1)
                .save(provider);

        // 4940  custom_mold_recipes
        machine("plasma_condenser", "mold_module:neutronium_sphere")
                .circuitMeta(31)
                .inputItems(item("kubejs:neutron_plasma_containment_cell", 1))
                .inputFluids(fluid("gtceu:liquid_helium", 32000L))
                .outputItems(item("kubejs:neutronium_sphere", 4))
                .outputItems(item("kubejs:plasma_containment_cell", 1))
                .outputFluids(fluid("gtceu:helium", 32000L))
                .EUt(1966080L)
                .duration(1)
                .save(provider);

        // 4941  custom_mold_recipes
        machine("plasma_condenser", "mold_module:iron_ingot")
                .circuitMeta(32)
                .inputFluids(fluid("gtceu:iron_plasma", 144L))
                .inputFluids(fluid("gtceu:liquid_helium", 14400L))
                .outputItems(item("minecraft:iron_ingot", 1))
                .outputFluids(fluid("gtceu:helium", 14400L))
                .EUt(1966080L)
                .duration(1)
                .save(provider);

        // 4942  custom_mold_recipes
        machine("plasma_condenser", "mold_module:nickel_ingot")
                .circuitMeta(32)
                .inputFluids(fluid("gtceu:nickel_plasma", 144L))
                .inputFluids(fluid("gtceu:liquid_helium", 14400L))
                .outputItems(item("gtceu:nickel_ingot", 1))
                .outputFluids(fluid("gtceu:helium", 14400L))
                .EUt(1966080L)
                .duration(1)
                .save(provider);

        // 4943  custom_mold_recipes
        machine("fluid_solidifier", "mold_module:degenerate_rhenium_plate")
                .circuitMeta(2)
                .inputFluids(fluid("gtceu:liquid_degenerate_rhenium", 144L))
                .outputItems(item("gtceu:degenerate_rhenium_plate", 1))
                .EUt(7L)
                .duration(1)
                .save(provider);
    }

    private static void custom_lens_recipes1(Consumer<FinishedRecipe> provider) {
        // 4944  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/raw_photon_carrying_wafer")
                .circuitMeta(32)
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .inputFluids(fluid("gtceu:photoresist", 100L))
                .outputItems(item("kubejs:raw_photon_carrying_wafer", 1))
                .duration(1)
                .EUt(1966080L)
                .save(provider);

        // 4945  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/prepared_cosmic_soc_wafer")
                .circuitMeta(31)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 100L))
                .outputItems(item("kubejs:prepared_cosmic_soc_wafer", 1))
                .duration(1)
                .EUt(31457280L)
                .save(provider);

        // 4946  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/high_precision_crystal_soc")
                .circuitMeta(30)
                .inputItems(item("gtceu:crystal_soc", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 100L))
                .outputItems(item("kubejs:high_precision_crystal_soc", 1))
                .duration(1)
                .EUt(7864320L)
                .save(provider);

        // 4947  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/nm_wafer")
                .circuitMeta(29)
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .inputFluids(fluid("gtceu:photoresist", 100L))
                .outputItems(item("kubejs:nm_wafer", 1))
                .duration(1)
                .EUt(491520L)
                .save(provider);

        // 4948  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/pm_wafer")
                .circuitMeta(28)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 100L))
                .outputItems(item("kubejs:pm_wafer", 1))
                .duration(1)
                .EUt(1966080L)
                .save(provider);

        // 4949  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/fm_wafer")
                .circuitMeta(27)
                .inputItems(item("kubejs:pm_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 100L))
                .outputItems(item("kubejs:fm_wafer", 1))
                .duration(1)
                .EUt(7864320L)
                .save(provider);

        // 4950  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/fullerene_dust2")
                .circuitMeta(26)
                .inputItems(item("gtceu:unfolded_fullerene_dust", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 5L))
                .outputItems(item("gtceu:fullerene_dust", 1))
                .duration(1)
                .EUt(7864320L)
                .save(provider);

        // 4951  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/lanthanum_embedded_fullerene_dust2")
                .circuitMeta(25)
                .inputItems(item("gtceu:lanthanum_fullerene_mix_dust", 2))
                .inputFluids(fluid("gtceu:euv_photoresist", 5L))
                .outputItems(item("gtceu:lanthanum_embedded_fullerene_dust", 2))
                .duration(1)
                .EUt(7864320L)
                .save(provider);

        // 4952  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/primary_soc_wafer_from_prepare")
                .circuitMeta(24)
                .inputItems(item("gtladditions:prepare_primary_soc_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 100L))
                .outputItems(item("gtladditions:primary_soc_wafer", 1))
                .duration(1)
                .EUt(7864320L)
                .save(provider);

        // 4953  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/spacetime_soc_wafer_from_prepare")
                .circuitMeta(23)
                .inputItems(item("gtladditions:prepare_spacetime_soc_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 100L))
                .outputItems(item("gtladditions:spacetime_soc_wafer", 1))
                .duration(1)
                .EUt(31457280L)
                .save(provider);

        // 4954  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/chaos_soc_wafer_from_dragon")
                .circuitMeta(22)
                .inputItems(item("gtladditions:dragon_element_starmetal_wafer", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 100L))
                .outputItems(item("gtladditions:chaos_soc_wafer", 1))
                .duration(1)
                .EUt(1966080L)
                .save(provider);

        // 4955  custom_lens_recipes
        machine("dimensional_focus_engraving_array", "lens_module:focus/extraordinary_soc_wafer_from_prepare")
                .circuitMeta(21)
                .inputItems(item("gtladditions:prepare_extraordinary_soc_wafer", 1))
                .inputFluids(fluid("gtceu:photoresist", 100L))
                .outputItems(item("gtladditions:extraordinary_soc_wafer", 1))
                .duration(1)
                .EUt(491520L)
                .save(provider);
    }

    private static void custom_lens_recipes2(Consumer<FinishedRecipe> provider) {
        // 4956  custom_lens_recipes
        machine("precision_laser_engraver", "lens_module:precision/prepared_cosmic_soc_wafer1")
                .circuitMeta(32)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("kubejs:prepared_cosmic_soc_wafer", 1))
                .duration(1)
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 1000L))
                .EUt(31457280L)
                .save(provider);

        // 4957  custom_lens_recipes
        machine("precision_laser_engraver", "lens_module:precision/high_precision_crystal_soc2")
                .circuitMeta(31)
                .inputItems(item("gtceu:crystal_soc", 1))
                .outputItems(item("kubejs:high_precision_crystal_soc", 1))
                .duration(1)
                .inputFluids(fluid("gtceu:euv_photoresist", 1000L))
                .EUt(7864320L)
                .save(provider);

        // 4958  custom_lens_recipes
        machine("precision_laser_engraver", "lens_module:precision/nm_wafer3")
                .circuitMeta(30)
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .outputItems(item("kubejs:nm_wafer", 1))
                .duration(1)
                .inputFluids(fluid("gtceu:photoresist", 1000L))
                .EUt(491520L)
                .save(provider);

        // 4959  custom_lens_recipes
        machine("precision_laser_engraver", "lens_module:precision/pm_wafer4")
                .circuitMeta(29)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("kubejs:pm_wafer", 1))
                .duration(1)
                .inputFluids(fluid("gtceu:euv_photoresist", 1000L))
                .EUt(1966080L)
                .save(provider);

        // 4960  custom_lens_recipes
        machine("precision_laser_engraver", "lens_module:precision/fm_wafer5")
                .circuitMeta(28)
                .inputItems(item("kubejs:pm_wafer", 1))
                .outputItems(item("kubejs:fm_wafer", 1))
                .duration(1)
                .EUt(7864320L)
                .save(provider);

        // 4961  custom_lens_recipes
        machine("precision_laser_engraver", "lens_module:precision/raw_photon_carrying_wafer6")
                .circuitMeta(27)
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .outputItems(item("kubejs:raw_photon_carrying_wafer", 1))
                .duration(1)
                .inputFluids(fluid("gtceu:photoresist", 1000L))
                .EUt(1966080L)
                .save(provider);

        // 4962  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/fullerene_dust")
                .circuitMeta(32)
                .inputItems(item("gtceu:unfolded_fullerene_dust", 1))
                .outputItems(item("gtceu:fullerene_dust", 1))
                .duration(1)
                .inputFluids(fluid("gtceu:nitrogen", 10000L))
                .outputFluids(fluid("gtceu:ammonia", 10000L))
                .EUt(2000000L)
                .save(provider);

        // 4963  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/exotic_wafer")
                .circuitMeta(31)
                .inputItems(item("gtceu:highly_advanced_soc_wafer", 1))
                .outputItems(item("kubejs:exotic_wafer", 1))
                .duration(1)
                .EUt(1966080L)
                .save(provider);

        // 4964  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/diffractor_grating_mirror")
                .circuitMeta(30)
                .inputItems(item("kubejs:photocoated_hassium_wafer", 1))
                .outputItems(item("kubejs:diffractor_grating_mirror", 1))
                .duration(1)
                .EUt(31457280L)
                .save(provider);

        // 4965  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/ilc_wafer")
                .circuitMeta(29)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:ilc_wafer", 64))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4966  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/ram_wafer")
                .circuitMeta(28)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:ram_wafer", 64))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4967  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/lpic_wafer")
                .circuitMeta(27)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:lpic_wafer", 64))
                .duration(1)
                .EUt(122880L)
                .save(provider);
    }

    private static void custom_lens_recipes3(Consumer<FinishedRecipe> provider) {
        // 4968  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/simple_soc_wafer")
                .circuitMeta(26)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:simple_soc_wafer", 64))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4969  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/ulpic_wafer")
                .circuitMeta(25)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:ulpic_wafer", 64))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4970  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/cpu_wafer")
                .circuitMeta(24)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:cpu_wafer", 64))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4971  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/soc_wafer")
                .circuitMeta(23)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:soc_wafer", 32))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4972  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/nor_memory_wafer")
                .circuitMeta(22)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:nor_memory_wafer", 32))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4973  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/mpic_wafer")
                .circuitMeta(21)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:mpic_wafer", 32))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4974  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/nand_memory_wafer")
                .circuitMeta(20)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:nand_memory_wafer", 32))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4975  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/advanced_soc_wafer")
                .circuitMeta(19)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:advanced_soc_wafer", 8))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4976  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/highly_advanced_soc_wafer")
                .circuitMeta(18)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .outputItems(item("gtceu:highly_advanced_soc_wafer", 4))
                .duration(1)
                .EUt(122880L)
                .save(provider);

        // 4977  custom_lens_recipes
        machine("laser_engraver", "lens_module:laser/lanthanum_embedded_fullerene_dust")
                .circuitMeta(17)
                .inputItems(item("gtceu:lanthanum_fullerene_mix_dust", 2))
                .outputItems(item("gtceu:lanthanum_embedded_fullerene_dust", 2))
                .duration(1)
                .inputFluids(fluid("gtceu:nitrogen", 10000L))
                .outputFluids(fluid("gtceu:ammonia", 10000L))
                .EUt(1966080L)
                .save(provider);

        // 4978  custom_lens_recipes
        machine("nano_forge", "lens_module:nano/carbon_nanoswarm")
                .circuitMeta(32)
                .inputItems(item("gtceu:carbon_block", 64))
                .inputItems(item("gtceu:soc", 64))
                .outputItems(item("gtceu:carbon_nanoswarm", 64))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .inputFluids(fluid("gtceu:lubricant", 20000L))
                .duration(1)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 4979  custom_lens_recipes
        machine("nano_forge", "lens_module:nano/glowstone_nanoswarm")
                .circuitMeta(31)
                .inputItems(item("minecraft:glowstone", 64))
                .inputItems(item("gtceu:advanced_soc", 64))
                .outputItems(item("gtceu:glowstone_nanoswarm", 64))
                .inputFluids(fluid("gtceu:uu_amplifier", 10000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .inputFluids(fluid("gtceu:lubricant", 20000L))
                .duration(1)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);
    }

    private static void custom_lens_recipes4(Consumer<FinishedRecipe> provider) {
        // 4980  custom_lens_recipes
        machine("nano_forge", "lens_module:nano/copper_nanoswarm")
                .circuitMeta(30)
                .inputItems(item("minecraft:copper_block", 8))
                .inputItems(item("gtceu:soc", 8))
                .outputItems(item("gtceu:copper_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadah", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 10000L))
                .inputFluids(fluid("gtceu:bismuth", 10000L))
                .duration(1)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 4981  custom_lens_recipes
        machine("nano_forge", "lens_module:nano/iron_nanoswarm")
                .circuitMeta(29)
                .inputItems(item("minecraft:iron_block", 8))
                .inputItems(item("gtceu:soc", 8))
                .outputItems(item("gtceu:iron_nanoswarm", 1))
                .inputFluids(fluid("gtceu:naquadah", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 10000L))
                .inputFluids(fluid("gtceu:bismuth", 10000L))
                .duration(1)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 4982  custom_lens_recipes
        machine("nano_forge", "lens_module:nano/gold_nanoswarm")
                .circuitMeta(28)
                .inputItems(item("minecraft:gold_block", 8))
                .inputItems(item("gtceu:soc", 16))
                .outputItems(item("gtceu:gold_nanoswarm", 1))
                .inputFluids(fluid("gtceu:enriched_naquadah", 2000L))
                .inputFluids(fluid("gtceu:soldering_alloy", 20000L))
                .inputFluids(fluid("gtceu:bismuth", 20000L))
                .duration(1)
                .EUt(491520L)
                .addData("nano_forge_tier", 1)
                .save(provider);

        // 4983  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:photon/chaos_soc_wafer_photon")
                .circuitMeta(32)
                .inputItems(item("gtladditions:dragon_element_starmetal_wafer", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 75L))
                .outputItems(item("gtladditions:chaos_soc_wafer", 1))
                .duration(1)
                .EUt(491520L)
                .save(provider);

        // 4984  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:photon/spacetime_soc_wafer_photon")
                .circuitMeta(31)
                .inputItems(item("gtladditions:prepare_spacetime_soc_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 75L))
                .outputItems(item("gtladditions:spacetime_soc_wafer", 1))
                .duration(1)
                .EUt(1966080L)
                .save(provider);

        // 4985  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:photon/primary_soc_wafer_photon")
                .circuitMeta(30)
                .inputItems(item("gtladditions:prepare_primary_soc_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 75L))
                .outputItems(item("gtladditions:primary_soc_wafer", 1))
                .duration(1)
                .EUt(31457280L)
                .save(provider);

        // 4986  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:photon/prepared_cosmic_soc_wafer")
                .circuitMeta(29)
                .inputItems(item("kubejs:taranium_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 50L))
                .outputItems(item("kubejs:prepared_cosmic_soc_wafer", 1))
                .duration(1)
                .EUt(31457280L)
                .save(provider);

        // 4987  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:photon/extraordinary_soc_wafer_photon")
                .circuitMeta(28)
                .inputItems(item("gtladditions:prepare_extraordinary_soc_wafer", 1))
                .inputFluids(fluid("gtceu:photoresist", 75L))
                .outputItems(item("gtladditions:extraordinary_soc_wafer", 1))
                .duration(1)
                .EUt(491520L)
                .save(provider);

        // 4988  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:lens_replace/raw_photon_carrying_wafer")
                .circuitMeta(20)
                .notConsumable(item("kubejs:lithography_mask", 1))
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .inputFluids(fluid("gtceu:photoresist", 50L))
                .outputItems(item("kubejs:raw_photon_carrying_wafer", 1))
                .duration(240)
                .EUt(491520L)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4989  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:lens_replace/nm_wafer")
                .circuitMeta(17)
                .notConsumable(item("kubejs:lithography_mask", 1))
                .inputItems(item("kubejs:rutherfordium_neutronium_wafer", 1))
                .inputFluids(fluid("gtceu:photoresist", 50L))
                .outputItems(item("kubejs:nm_wafer", 1))
                .duration(400)
                .EUt(122880L)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4990  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:lens_replace/pm_wafer")
                .circuitMeta(21)
                .notConsumable(item("kubejs:lithography_mask", 1))
                .inputItems(item("kubejs:taranium_wafer", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 50L))
                .outputItems(item("kubejs:pm_wafer", 1))
                .duration(800)
                .EUt(491520L)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4991  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:lens_replace/fm_wafer")
                .circuitMeta(22)
                .notConsumable(item("kubejs:grating_lithography_mask", 1))
                .inputItems(item("kubejs:pm_wafer", 1))
                .inputFluids(fluid("gtceu:gamma_rays_photoresist", 50L))
                .outputItems(item("kubejs:fm_wafer", 1))
                .duration(1080)
                .EUt(1966080L)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);
    }

    private static void custom_lens_recipes5(Consumer<FinishedRecipe> provider) {
        // 4992  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:lens_replace/high_precision_crystal_soc")
                .circuitMeta(25)
                .notConsumable(item("kubejs:lithography_mask", 1))
                .inputItems(item("gtceu:crystal_soc", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 50L))
                .outputItems(item("kubejs:high_precision_crystal_soc", 1))
                .duration(960)
                .EUt(1966080L)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4993  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:lens_replace/fullerene_dust")
                .circuitMeta(30)
                .inputItems(item("gtceu:unfolded_fullerene_dust", 1))
                .inputFluids(fluid("gtceu:euv_photoresist", 5L))
                .outputItems(item("gtceu:fullerene_dust", 1))
                .duration(100)
                .EUt(7864320L)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);

        // 4994  custom_lens_recipes
        machine("photon_matrix_etch", "lens_module:lens_replace/lanthanum_embedded_fullerene_dust")
                .circuitMeta(27)
                .inputItems(item("gtceu:lanthanum_fullerene_mix_dust", 2))
                .inputFluids(fluid("gtceu:euv_photoresist", 5L))
                .outputItems(item("gtceu:lanthanum_embedded_fullerene_dust", 2))
                .duration(80)
                .EUt(7864320L)
                .cleanroom(CleanroomType.CLEANROOM)
                .save(provider);
    }

    private static void custom_medical1(Consumer<FinishedRecipe> provider) {
        // 4999  custom_medical_dusts
        machine("large_chemical_reactor", "kubejs:easier_rad_away_dust")
                .inputItems(item("gtceu:iodine_dust", 5))
                .inputItems(item("gtceu:saltpeter_dust", 25))
                .notConsumable(item("gtceu:luv_robot_arm", 8))
                .inputFluids(fluid("gtceu:iron", 3024L))
                .inputFluids(fluid("gtceu:carbon", 17856L))
                .inputFluids(fluid("gtceu:oxygen", 35000L))
                .inputFluids(fluid("gtceu:nitrogen", 64000L))
                .inputFluids(fluid("gtceu:hydrogen", 115000L))
                .outputItems(item("gtceu:rad_away_dust", 1))
                .EUt(7680L)
                .duration(200)
                .save(provider);

        // 5000  custom_medical_dusts
        machine("large_chemical_reactor", "kubejs:easier_paracetamol_dust")
                .inputItems(item("gtceu:carbon_dust", 384))
                .notConsumable(item("gtceu:luv_robot_arm", 8))
                .inputFluids(fluid("gtceu:nitrogen_dioxide", 48000L))
                .inputFluids(fluid("gtceu:hydrogen", 432000L))
                .outputItems(item("gtceu:paracetamol_dust", 1))
                .EUt(7680L)
                .duration(200)
                .save(provider);
    }

    private static void stone_dust_distortion1(Consumer<FinishedRecipe> provider) {
        // 5002  stone_dust_distortion
        machine("distort", "gtl_enhancedcore:stone_dust_distortion")
                .inputItems(item("gtceu:stone_dust", 24))
                .notConsumable(item("gtlcore:separation_electromagnet", 1))
                .inputFluids(fluid("gtceu:hydrofluoric_acid", 6000L))
                .inputFluids(fluid("gtceu:hydrogen", 60000L))
                .inputFluids(fluid("gtceu:bedrock_gas", 100L))
                .outputItems(item("gtceu:thallium_dust", 1))
                .outputItems(item("gtceu:tantalum_dust", 1))
                .outputItems(item("gtceu:hafnium_dust", 1))
                .outputItems(item("gtceu:tungsten_dust", 1))
                .outputItems(item("gtceu:uranium_235_dust", 1))
                .outputItems(item("gtceu:thorium_dust", 1))
                .EUt(1966080L)
                .duration(200)
                .blastFurnaceTemp(1800)
                .save(provider);
    }
}

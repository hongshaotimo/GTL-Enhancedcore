package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.machine.IntegratedUniversalFactoryMachine;
import com.gtl.enhancedcore.common.recipe.iv.FairBudget;
import com.gtl.enhancedcore.common.recipe.iv.SuperBufferAutoName;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.gtl.enhancedcore.common.structure.IntegratedFactoryStructure;
import com.gtl.enhancedcore.common.util.FairRecipeSelector;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;

/** Geometry, registration and isolated-order contracts; does not start Minecraft. */
final class IntegratedFactoryRegression {
    private static int assertions;
    private static final Path JAVA = Path.of("src/main/java/com/gtl/enhancedcore");
    private static final String NAME = "integrated_universal_factory";
    private static final String JOINT_ID = "universal_joint_factory";

    static int run() throws Exception {
        check(IntegratedUniversalFactoryMachine.PARALLEL == 64, "fixed 64 parallel");
        check(IntegratedUniversalFactoryMachine.THREADS == 10, "fixed ten threads");
        structure();
        recipeEngine();
        registration();
        return assertions;
    }

    private static void structure() throws Exception {
        var fixtures = Path.of("src/test/resources/integrated-factory");
        var manifest = JsonParser.parseString(Files.readString(fixtures.resolve("manifest.json"))).getAsJsonObject();
        check(hash(Files.readAllBytes(fixtures.resolve(NAME + ".schem")))
                .equals(manifest.get("sourceSha256").getAsString()), "original schematic retained");
        check(manifest.getAsJsonObject("counts").get("J").getAsInt() == 4,
                "archived WorldEdit schematic records its four original lamps");
        // UJF-2 retains the archived panel coordinates, not the old factory body.
        var root = Path.of("src/main/resources/data/gtl_enhancedcore/structures");
        String resource = NAME + ".pattern.gz";
        check(Files.mismatch(root.resolve(resource), root.resolve("hollow").resolve(resource)) == -1,
                "UJF-2 normal and hollow blueprints are identical");
        var aisles = new ArrayList<String[]>();
        StructureData.read(Files.newInputStream(root.resolve(resource))).forEachAisle(aisles::add);
        check(aisles.size() == 40, "40 deep");
        var payload = new StringBuilder("107 65 40\n");
        var counts = new HashMap<String, Integer>();
        for (int z = 0; z < aisles.size(); z++) {
            var rows = aisles.get(z);
            check(rows.length == 65, "65 high");
            for (int y = 0; y < rows.length; y++) {
                String row = rows[y];
                check(row.length() == 107, "107 wide");
                payload.append(row).append('\n');
                for (int x = 0; x < row.length(); x++) {
                    char c = row.charAt(x);
                    counts.merge(String.valueOf(c), 1, Integer::sum);
                    boolean panel = z == 39 && x >= 88 && x <= 98 && y >= 2 && y <= 14;
                    if (panel) {
                        int radius = Math.max(Math.abs(x - 93), Math.abs(y - 8));
                        check(c == (radius == 0 ? 'C' : radius == 3 ? 'X' : 'Q'), "UJF-2 central panel and port ring");
                    } else check("ADWBOF. ".indexOf(c) >= 0, "only specified sheet/casing/lamp/air outside panel");
                }
            }
        }
        String digest = hash(payload.toString().getBytes(StandardCharsets.US_ASCII));
        var hollow = JsonParser.parseString(Files.readString(root.resolve("hollow/manifest.json")))
                .getAsJsonObject().getAsJsonObject("resources").getAsJsonObject("/data/gtl_enhancedcore/structures/" + resource);
        check(digest.equals("d3a6d604d802e425a07085a91e39c9b7781f96451da94528cf016c7fff743286")
                        && digest.equals(hollow.get("sourceSha256").getAsString())
                        && digest.equals(hollow.get("optimizedSha256").getAsString()), "reviewed UJF-2 geometry hash");
        check(hollow.get("opaqueSymbols").getAsString().equals("ADWBO") && hollow.get("remaining").getAsInt() == 1963,
                "UJF-2 fixed opaque palette and protected grid");
        check(counts.equals(java.util.Map.ofEntries(java.util.Map.entry(" ", 160845),java.util.Map.entry("W", 1476),java.util.Map.entry("B", 263),java.util.Map.entry(".", 115392),java.util.Map.entry("O", 65),java.util.Map.entry("F", 8),java.util.Map.entry("D", 4),java.util.Map.entry("A", 4),java.util.Map.entry("Q", 118),java.util.Map.entry("X", 24),java.util.Map.entry("C", 1))),
                "UJF-2 solid palette, required air and panel counts");
        for (String symbol : Set.of("C", "X", "Q"))
            check(counts.get(symbol) == manifest.getAsJsonObject("counts").get(symbol).getAsInt(),
                    "original panel count retained for " + symbol);
        check(counts.get("C") == 1 && aisles.get(39)[8].charAt(93) == 'C', "unique new controller position");
        check(counts.get("X") == 24 && counts.get("Q") == 118, "142 central panel hatch positions");
        String source = source("common/structure/IntegratedFactoryStructure.java");
        for (String ability : Set.of("MAINTENANCE", "INPUT_ENERGY")) check(source.contains("PartAbility." + ability), "allowed hatch " + ability);
        check(IntegratedFactoryStructure.MAX_SUPER_BUFFERS == 33
                        && source.contains("IvBufferRegistry.materialPorts(MAX_SUPER_BUFFERS)"),
                "ordinary material ports or up to 33 super pattern buffers can form the structure");
        for (String excluded : Set.of("PARALLEL_HATCH", "INPUT_LASER", "THREAD_MODIFIER", "IMPORT_ITEMS", "EXPORT_ITEMS",
                "IMPORT_FLUIDS", "EXPORT_FLUIDS")) {
            check(!source.contains(excluded), "no hatch outside the isolated-order contract: " + excluded);
        }
        check(source.contains(".where('Q', hatches)") && source.contains(".where('X', hatches)")
                && !source.contains("lamps().or(abilities)"), "panel predicates share global quotas; lamps reject hatches");
        check(source.contains(".where('A', requiredBlock(\"gtlcore:multi_functional_casing\"))")
                        && source.contains(".where('D', requiredBlock(\"gtceu:solid_machine_casing\"))")
                        && source.contains(".where('W', requiredBlock(\"gtceu:white_metal_sheet\"))")
                        && source.contains(".where('B', requiredBlock(\"gtceu:black_metal_sheet\"))") && source.contains(".where('O', requiredBlock(\"gtceu:orange_metal_sheet\"))") && source.contains(".where('F', lamps)")
                        && source.contains(".where('.', Predicates.air())") && !source.contains("Predicates.any()"),
                "UJF-2 fixed materials and required air");
    }

    private static void recipeEngine() throws Exception {
        String machine = source("common/machine/IntegratedUniversalFactoryMachine.java");
        String tiered = source("common/machine/TieredParallelMachine.java");
        String logic = source("common/recipe/iv/IvRecipeLogic.java");
        String buffers = source("common/recipe/iv/IvBuffers.java");
        String legacy = source("common/recipe/ThreadLimitedRecipeLogic.java");
        check(machine.contains("DraconicVolumes.of(getLevel()).track(this)")
                        && machine.contains("DraconicVolumes.of(getLevel()).untrack(this)"),
                "ordinary pattern retains the shell lifecycle without the structure replacement mixin");
        check(machine.contains("extends TieredParallelMachine") && !machine.contains("createRecipeLogic"),
                "same isolated-order scheduler as the four IV machines");
        check(tiered.contains("return new IvRecipeLogic(this);"), "IV scheduler owns every order");
        check(machine.contains("return THREADS;")
                        && machine.contains("return PARALLEL;"),
                "fixed threads and parallel");
        check(IntegratedUniversalFactoryMachine.THREADS == 10 && IntegratedUniversalFactoryMachine.PARALLEL == 64,
                "the fixed values stay 10 threads and 64 parallel");
        check(machine.contains("ivMaintenancePenalty()") && machine.contains("return false;"), "no IV maintenance penalty");
        check(logic.contains("ivMaintenancePenalty()) return super.getEuMultiplier();"), "native maintenance multiplier kept");
        check(buffers.contains("\"gtl_enhancedcore:universal_joint_factory\""), "buffers isolated and named per type");
        check(!legacy.contains("allRecipeTypes"), "retired all-type search removed");
        check(!machine.contains("MachineModeFancyConfigurator"), "automatic cross-type processing has no mode switch");
        long budget = (long)IntegratedUniversalFactoryMachine.PARALLEL * IntegratedUniversalFactoryMachine.THREADS;
        long[] wants = new long[IntegratedUniversalFactoryMachine.THREADS];
        Arrays.fill(wants, budget);
        for (long granted : FairBudget.divide(budget, wants, 0)) check(granted == 64, "ten concurrent orders share 640 fairly");
        check(FairBudget.divide(budget, new long[]{budget}, 0)[0] == 640, "a lone order may use the whole budget");
        var keys = new ArrayList<String>();
        for (int i = 0; i < 24; i++) keys.add("gtceu.type" + i);
        var names = new HashSet<String>();
        for (int i = 0; i < 24; i++) names.add(SuperBufferAutoName.keyForIndex(i, keys));
        check(names.size() == 24 && !names.contains(""), "24 buffers get 24 different recipe-type names");
        check(SuperBufferAutoName.keyForIndex(24, keys).isEmpty(), "extra buffers stay unnamed");
        var selector = new FairRecipeSelector<String>();
        var candidates = new HashSet<String>();
        for (int i = 0; i < 24; i++) candidates.add("buffer" + i + "/order");
        var visited = new HashSet<String>();
        for (int i = 0; i < 3; i++) {
            var selected = selector.select(candidates, IntegratedUniversalFactoryMachine.THREADS, id -> id);
            check(selected.size() == 10, "at most ten orders start per cycle");
            visited.addAll(selected);
        }
        check(visited.equals(candidates), "all queued orders receive turns");
    }

    private static void registration() throws Exception {
        String builder = source("common/registration/IntegratedFactoryRegistration.java");
        check(builder.contains(".pattern(IntegratedFactoryStructure::create)"), "joint factory uses UJF-2");
        var types = new ArrayList<String>();
        var matcher = Pattern.compile("(?:GTRecipeTypes|GTLRecipeTypes)\\.([A-Z_]+)").matcher(builder);
        int count = 0;
        while (matcher.find()) { types.add(matcher.group(1)); count++; }
        check(count == 33 && types.subList(0, 24).equals(java.util.List.of("BENDER_RECIPES", "COMPRESSOR_RECIPES", "FORGE_HAMMER_RECIPES",
                "CUTTER_RECIPES", "EXTRUDER_RECIPES", "LATHE_RECIPES", "WIREMILL_RECIPES", "FORMING_PRESS_RECIPES",
                "POLARIZER_RECIPES", "LASER_ENGRAVER_RECIPES", "FLUID_SOLIDFICATION_RECIPES", "ASSEMBLER_RECIPES",
                "CIRCUIT_ASSEMBLER_RECIPES", "CENTRIFUGE_RECIPES", "THERMAL_CENTRIFUGE_RECIPES", "ELECTROLYZER_RECIPES",
                "SIFTER_RECIPES", "MACERATOR_RECIPES", "EXTRACTOR_RECIPES", "DEHYDRATOR_RECIPES", "CHEMICAL_RECIPES",
                "MIXER_RECIPES", "CHEMICAL_BATH_RECIPES", "ORE_WASHER_RECIPES")),
                "Preserve all 24 original factory indexes and their buffer names");
        check(types.subList(24, 33).equals(java.util.List.of("ARC_FURNACE_RECIPES", "FLUID_HEATER_RECIPES",
                        "LIGHTNING_PROCESSOR_RECIPES", "AUTOCLAVE_RECIPES", "PACKER_RECIPES", "CANNER_RECIPES",
                        "ELECTROMAGNETIC_SEPARATOR_RECIPES", "BREWING_RECIPES", "FERMENTING_RECIPES")),
                "Append the nine published recipes in order without shifting a persisted index");
        check(builder.contains("\"block/multi_functional_casing\"") && builder.contains("\"block/multiblock/processing_array\""),
                "processing-plus textures retained");
        String mappings = source("common/event/RetiredFactoryMappings.java");
        String facade = source("common/machine/GTLEnhancedcoreMachines.java");
        String recipes = Files.readString(Path.of("src/main/resources/data/gtl_enhancedcore/equipment_recipes.json"));
        for (String id : Set.of("processing_plus", "assembling_plus", "separating_plus", "mixing_plus")) {
            check(facade.contains("\"" + id + "\"") && recipes.contains("\"output\": \"" + id + "\""),
                    "restored Plus factory registered and craftable: " + id);
        }
        check(facade.contains("integratedUniversalFactory = IntegratedFactoryRegistration.register();")
                && builder.contains(".multiblock(\"universal_joint_factory\", IntegratedUniversalFactoryMachine::new)") && recipes.contains("\"output\": \"universal_joint_factory\""),
                "joint factory uses the replacement registration id");
        var catalog = com.gtl.enhancedcore.common.recipe.EquipmentRecipeCatalog.read(new java.io.StringReader(recipes));
        var byOutput = new HashMap<String, com.gtl.enhancedcore.common.recipe.EquipmentRecipeCatalog.Recipe>();
        catalog.forEach(entry -> byOutput.put(entry.output(), entry));
        var joint = byOutput.get(JOINT_ID);
        check(joint.tier() == com.gtl.enhancedcore.common.recipe.EquipmentRecipeCatalog.TIERS.indexOf("mv")
                && joint.method().equals("assembler"), "joint factory recipe stays MV assembler");
        check(inputs(joint).equals(Set.of("gtl_enhancedcore:processing_plus x1", "gtl_enhancedcore:assembling_plus x1",
                "gtl_enhancedcore:separating_plus x1", "gtl_enhancedcore:mixing_plus x1",
                "#gtceu:circuits/mv x8", "gtceu:phenolic_circuit_board x16")),
                "joint factory consumes the four plus factories plus circuit boards");
        check(joint.fluids().size() == 1 && joint.fluids().get(0).id().equals("gtceu:soldering_alloy")
                && joint.fluids().get(0).amount() == 576, "MV assembler solder retained");
        for (String id : Set.of("processing_plus", "assembling_plus", "separating_plus", "mixing_plus")) {
            check(!inputs(byOutput.get(id)).equals(inputs(joint)), "joint factory recipe is not a copy of " + id);
        }
        check(mappings.contains("integrated_universal_factory"), "old joint factory mapping retained");
        check(!mappings.contains("neutron_control_factory_mk2"), "retired neutron factory MK2 is not remapped");
        for (String registry : Set.of("ITEM", "BLOCK", "BLOCK_ENTITY_TYPE")) {
            check(mappings.contains("Registries." + registry + ","), "old save registry remapped: " + registry);
        }
        for (String language : Set.of("zh_cn", "en_us")) {
            var lang = JsonParser.parseString(Files.readString(Path.of(
                    "src/main/resources/assets/gtl_enhancedcore/lang/" + language + ".json"))).getAsJsonObject();
            check(lang.has("block.gtl_enhancedcore." + JOINT_ID), "localized machine name");
            String base = "tooltip.gtl_enhancedcore." + JOINT_ID;
            String intro = lang.get(base + ".intro").getAsString();
            String parallel = lang.get(base + ".parallel").getAsString();
            check(intro.contains(language.equals("zh_cn") ? "同时" : "at once")
                            && parallel.contains("§f64§r") && parallel.split("%s", -1).length == 3,
                    language + " joint factory example and shared capacity");
        }
    }

    private static Set<String> inputs(com.gtl.enhancedcore.common.recipe.EquipmentRecipeCatalog.Recipe recipe) {
        var inputs = new HashSet<String>();
        for (var ingredient : recipe.ingredients()) {
            inputs.add((ingredient.tag() ? "#" : "") + ingredient.id() + " x" + ingredient.count());
        }
        return inputs;
    }

    private static String source(String path) throws Exception { return Files.readString(JAVA.resolve(path)); }
    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        assertions++;
    }
}

package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.structure.StructureData;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Resource and source-contract checks; Forge behavior is covered by the isolated server fixture. */
final class Audit20260925Regression {
    private static int assertions;
    private static final Path JAVA = Path.of("src/main/java/com/gtl/enhancedcore");

    static int run() throws Exception {
        var root = Path.of("src/main/resources/data/gtl_enhancedcore/structures/gtl");
        var fixtures = Path.of("src/test/resources/gtl-megastructures");
        var originals = JsonParser.parseString(Files.readString(fixtures.resolve("original/bindings.json"))).getAsJsonObject();
        assertions = 0;
        audit(StructureReview.LEGACY, fixtures, originals, true);
        audit(root, fixtures, originals, false);
        String loader = source("common/structure/GtlMegastructurePatterns.java");
        check(loader.contains("var source = matches[point.get(0).getAsInt()][point.get(1).getAsInt()][point.get(2).getAsInt()]")
                && loader.contains("case \"original\" -> binding.has(\"previewFirst\")")
                && loader.contains("predicate = Predicates.heatingCoils();"), "sampled originals and context-aware coils");
        check(source("common/recipe/iv/IvTaskLog.java").contains("\"gtl.enhancedcore.iv.traceTicks\", \"false\""), "tick tracing is opt-in");
        check(source("common/recipe/iv/IvBufferConfigurator.java").contains("Component.translatable(job.error)"), "job status localizes on display");
        check(source("network/MachinePacketAccess.java").contains("menu.getModularUI().holder"), "buttons require the sender's open machine UI");
        for (String machine : List.of("LargeFurnaceMachine", "BasicOreProcessingPlantMachine")) {
            check(source("common/machine/" + machine + ".java").contains("public void onPartUnload()"), machine + " clears unloaded thread part");
        }
        check(source("mixin/gtlcore/SpaceProbeRecipeNoCWUMixin.java").contains("new java.util.HashMap<>(this.tickInputs)"), "constructor does not mutate caller map");
        check(source("mixin/gtceu/MultiblockControllerLockFixMixin.java").contains("finally {\n                lock.unlock();"), "concrete GTL controller releases its lock");
        check(source("common/machine/CausalityTerminalMachine.java").contains("if (!this.isRecipeLogicAvailable()) return;"), "unloaded structure does not cancel paid causality work");
        check(source("common/machine/hatch/QuantumDataAccessHatchMachine.java").contains("this.cachedGeneration != recipeGeneration"), "research cache invalidates after datapack reload");
        return assertions;
    }

    private static void audit(Path root, Path fixtures, com.google.gson.JsonObject originals, boolean historical) throws Exception {
        var manifest = JsonParser.parseString(Files.readString(root.resolve("manifest.json"))).getAsJsonObject();
        var expected = new java.util.HashSet<>(originals.keySet());
        check(expected.remove("suprachronal_assembly_line") && expected.size() == 11, "legacy base GTL hosts");
        if (!historical) expected.addAll(List.of("biological_simulation_laboratory", "large_incubator", "petrochemical_plant"));
        check(manifest.keySet().equals(expected), "base replacements, excluding the separate SAL-4 upgrade");
        for (var entry : manifest.entrySet()) {
            var spec = entry.getValue().getAsJsonObject();
            var original = originals.getAsJsonObject(entry.getKey());
            String name = entry.getKey();
            var evidence = historical ? null : StructureReview.verify(name, spec, root.resolve(name + ".pattern.gz"));
            List<String[]> oldAisles = new ArrayList<>();
            if (original != null) {
                var oldPattern = fixtures.resolve("original/" + name + ".pattern.gz");
                StructureData.read(Files.newInputStream(oldPattern)).forEachAisle(oldAisles::add);
                if (!historical) try (var in = new java.util.zip.GZIPInputStream(Files.newInputStream(oldPattern))) {
                    check(StructureReview.hash(in.readAllBytes()).equals(evidence.get("oldPayloadSha256").getAsString()),
                            name + " upstream pattern");
                }
                check(original.get("size").equals(spec.get("originalSize")), name + " upstream dimensions");
            } else {
                check(!historical && evidence.has("oldRows"), name + " distinct new review");
                var rows = evidence.getAsJsonArray("oldRows");
                var dims = spec.getAsJsonArray("originalSize");
                int h = dims.get(1).getAsInt();
                check(rows.size() == h * dims.get(2).getAsInt(), name + " archived depth and height");
                for (int z = 0; z < rows.size(); z += h) {
                    String[] lines = new String[h];
                    for (int y = 0; y < h; y++) {
                        lines[y] = rows.get(z + y).getAsString();
                        check(lines[y].length() == dims.get(0).getAsInt(), name + " archived width");
                    }
                    oldAisles.add(lines);
                }
            }
            var size = spec.getAsJsonArray("size");
            List<String[]> aisles = new ArrayList<>();
            StructureData.read(Files.newInputStream(root.resolve(entry.getKey() + ".pattern.gz"))).forEachAisle(aisles::add);
            check(aisles.size() == size.get(2).getAsInt(), entry.getKey() + " depth");
            Map<String, Integer> counts = new HashMap<>();
            StringBuilder payload = new StringBuilder(size.get(0) + " " + size.get(1) + " " + size.get(2) + "\n");
            for (String[] aisle : aisles) {
                check(aisle.length == size.get(1).getAsInt(), entry.getKey() + " height");
                for (String row : aisle) {
                    check(row.length() == size.get(0).getAsInt(), entry.getKey() + " width");
                    payload.append(row).append('\n');
                    for (char symbol : row.toCharArray()) counts.merge(String.valueOf(symbol), 1, Integer::sum);
                }
            }
            check(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(payload.toString().getBytes(StandardCharsets.US_ASCII)))
                    .equals((historical ? spec.get("sha256") : evidence.get("payloadSha256")).getAsString()), name + " reviewed payload");
            check(counts.size() == spec.getAsJsonObject("counts").size(), entry.getKey() + " symbol set");
            for (var count : counts.entrySet()) {
                check(spec.getAsJsonObject("counts").get(count.getKey()).getAsInt() == count.getValue(), entry.getKey() + " symbol counts");
                var binding = spec.getAsJsonObject("bindings").getAsJsonObject(count.getKey());
                if (binding.get("mode").getAsString().equals("any")
                        || binding.get("mode").getAsString().equals("literal")) continue;
                String symbol = count.getKey();
                if (binding.get("mode").getAsString().equals("air")) {
                    check(name.equals("large_incubator") && symbol.equals("H") && count.getValue() == 7034,
                            "LIC-1 mandatory air");
                    continue;
                }
                if (binding.get("mode").getAsString().equals("heating_coils")) {
                    check(name.equals("petrochemical_plant") && symbol.equals("D") && count.getValue() == 35
                            && StructureReview.offers(evidence, symbol, "gtceu:cupronickel_coil_block")
                            && evidence.getAsJsonObject("candidates").getAsJsonArray(symbol).size() == 17, "PCP-1 coil context");
                    continue;
                }
                var sample = binding.getAsJsonArray("sample");
                char oldSymbol = oldAisles.get(sample.get(0).getAsInt())[sample.get(1).getAsInt()]
                        .charAt(sample.get(2).getAsInt());
                if (!historical && binding.has("block"))
                    check(StructureReview.offers(evidence, symbol, binding.get("block").getAsString()), name + " observed block " + symbol);
                if (original == null) {
                    check(sample.equals(evidence.getAsJsonObject("samples").get(String.valueOf(oldSymbol))), name + " archived sample " + symbol);
                    var material = evidence.getAsJsonObject("materials").getAsJsonArray(symbol).get(0).getAsString().split("\\[")[0];
                    if (symbol.equals("C")) material = spec.get("namespace").getAsString() + ":" + name;
                    if (symbol.equals("X")) material = spec.get("hatchFallback").getAsString();
                    if (name.equals("petrochemical_plant") && symbol.equals("H")) {
                        material = "gtceu:ev_muffler_hatch";
                        check(!StructureReview.offers(evidence, symbol, spec.get("hatchFallback").getAsString()), "PCP-1 dedicated mufflers");
                    }
                    check(StructureReview.offers(evidence, symbol, material), name + " observed material " + symbol);
                    continue;
                }
                var oldBinding = original.getAsJsonObject("predicates").getAsJsonObject(String.valueOf(oldSymbol));
                check(oldBinding != null && oldBinding.get("sample").equals(sample), entry.getKey() + " original predicate provenance");
                if (binding.has("block")) {
                    if (!historical && !binding.get("block").equals(oldBinding.get("block"))) {
                        String requested = switch (name + "/" + symbol) {
                            case "advanced_vacuum_drying_furnace/I" -> "gtceu:nichrome_coil_block";
                            case "mega_presser/V", "mega_wiremill/V" -> "kubejs:titansteel_coil_block";
                            default -> throw new AssertionError(name + " unexpected material change " + symbol);
                        };
                        check(oldBinding.get("note").getAsString().equals("heatingCoils")
                                && binding.get("mode").getAsString().equals("original")
                                && oldBinding.get("block").getAsString().equals("gtceu:cupronickel_coil_block")
                                && binding.get("block").getAsString().equals(requested)
                                && StructureReview.offers(evidence, symbol, oldBinding.get("block").getAsString())
                                && evidence.getAsJsonObject("candidates").getAsJsonArray(symbol).size() == 17,
                                name + " old and authored materials offered at the same coil sample");
                    } else check(binding.get("block").equals(oldBinding.get("block")), name + " original block registry ID");
                }
            }
            check(counts.get(spec.get("controller").getAsString()) == 1, entry.getKey() + " unique controller");
            Map<String, Integer> ports = switch (name) {
                case "biological_simulation_laboratory" -> Map.of("X", 88);
                case "large_incubator" -> Map.of("X", 40);
                case "petrochemical_plant" -> Map.of("X", 38, "H", 3);
                case "mega_extractor" -> Map.of("#", 174);
                case "advanced_vacuum_drying_furnace" -> Map.of("#", 58);
                default -> Map.of("#", 24);
            };
            var hatches = spec.getAsJsonArray("hatches");
            check(hatches.size() == ports.size() && ports.entrySet().stream().allMatch(p ->
                    hatches.contains(new com.google.gson.JsonPrimitive(p.getKey())) && p.getValue().equals(counts.get(p.getKey())))
                    && spec.get("diamondOreMarkers").getAsInt() == ports.values().stream().mapToInt(i -> i).sum(),
                    name + " exact source-marked banks");
            var center = spec.getAsJsonArray("controllerPosition");
            char controller = original == null ? 'C' : '@';
            check(spec.get("controller").getAsString().charAt(0) == controller
                    && aisles.get(center.get(2).getAsInt())[center.get(1).getAsInt()].charAt(center.get(0).getAsInt()) == controller,
                    name + " oriented controller anchor");
            if (historical) {
                Path input = (spec.has("sourceSchematic") ? root : fixtures).resolve(name + ".schem");
                check(StructureReview.hash(Files.readAllBytes(input)).equals(spec.get("sourceSha256").getAsString()),
                        name + " historical WorldEdit source");
            }
            check(!spec.get("sourceSize").equals(spec.get("originalSize")), name + " new geometry replaces old export");
        }
    }

    private static String source(String path) throws Exception { return Files.readString(JAVA.resolve(path)).replace("\r\n", "\n"); }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        assertions++;
    }
}

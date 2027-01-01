package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Current request contracts: distinct controller cosmetics and structural port fallbacks. */
final class RequestedStructuresRegression {
    private static int checks;
    static int run() throws Exception {
        int result = runReviewed();
        return result + RequestedStructureBatchRegression.run();
    }
    static int runReviewed() throws Exception {
        checks = 0;
        Path javaRoot = Path.of("src/main/java/com/gtl/enhancedcore");
        String definitions = Files.readString(javaRoot.resolve("common/registration/SpecialMachineRegistration.java"));
        String dragon = method(definitions, "registerDragonFieldProliferationCore");
        check(dragon.contains("requiredBlockBlock(\"gtlcore:dragon_strength_tritanium_casing\")")
                        && dragon.contains("block/casings/extreme_strength_tritanium_casing"), "dragon native texture reference");
        String structures = Files.readString(javaRoot.resolve("common/data/machines/multiblock/GTLStructures.java"));
        check(structures.contains(".where('X', block(\"gtlcore:dragon_strength_tritanium_casing\")"), "dragon empty ports");
        String machine = Files.readString(javaRoot.resolve("common/machine/BasicOreProcessingPlantMachine.java"));
        check(machine.contains("BASE_THREADS = 1") && machine.contains("THREADS_PER_TIER = 4"), "ore plant gains four threads per tier");
        Path root = Path.of("src/main/resources/data/gtl_enhancedcore/structures");
        var hollow = JsonParser.parseString(Files.readString(root.resolve("hollow/manifest.json"))).getAsJsonObject().getAsJsonObject("resources");
        var manifests = JsonParser.parseString(Files.readString(root.resolve("gtl/manifest.json"))).getAsJsonObject();
        for (var target : Map.of("mega_extractor", 174, "advanced_vacuum_drying_furnace", 58).entrySet()) {
            String name = target.getKey();
            var spec = manifests.getAsJsonObject(name);
            check(spec.get("diamondOreMarkers").getAsInt() == target.getValue(), name + " exact reviewed hatch count");
            check(!spec.has("appearance") && !spec.has("casingReplacements"), name + " retain native controller and source palette");
            String fallback = name.equals("mega_extractor") ? "gtlcore:hyper_mechanical_casing"
                    : "gtceu:high_power_casing";
            check(spec.getAsJsonObject("bindings").getAsJsonObject("#").get("fallback").getAsString().equals(fallback),
                    name + " requested empty port casing");
            var review = hollow.getAsJsonObject("/data/gtl_enhancedcore/structures/gtl/" + name + ".pattern.gz");
            check(!review.has("optimizedResource") && review.get("removed").getAsInt() == 0, name + " cannot load stale deletion mask");
        }
        var targets = Map.of("dragon_field_proliferation_core", new int[]{249,108,114,24},
                "high_flux_breeder_reactor", new int[]{55,58,49,112});
        for (var target : targets.entrySet()) {
            String name = target.getKey();
            var spec = JsonParser.parseString(Files.readString(root.resolve(name + ".json"))).getAsJsonObject();
            int[] expected = target.getValue();
            for (int i=0;i<3;i++) check(spec.getAsJsonArray("size").get(i).getAsInt() == expected[i], name + " reviewed dimension");
            check(spec.get("diamondOreMarkers").getAsInt() == expected[3], name + " reviewed marker count");
            boolean isDragon = name.equals("dragon_field_proliferation_core");
            check(spec.get("sourceRevision").getAsString().equals(isDragon ? "DF-3" : "HFBR-1"), name + " current source revision");
            if (isDragon) {
                check(spec.get("sourceSha256").getAsString().equals("34665a41a7f7686fdf3ff4be82992d7c633798a2530a3b9837e6435e5a88fe03"), "dragon DF-3 reviewed schematic");
                check(spec.get("hatchFallback").getAsString().equals("gtlcore:dragon_strength_tritanium_casing"), "dragon DF-3 hatch fallback");
            }
            if (isDragon) {
                check(spec.get("sourceSize").toString().equals("[252,108,120]")
                        && spec.get("trimOffsetXYZ").toString().equals("[2,0,6]")
                        && spec.get("sourceController").toString().equals("[125,5,7]")
                        && spec.get("sourceNormal").toString().equals("[0,0,-1]")
                        && spec.get("controllerPosition").toString().equals("[124,5,106]"), "DF-3 source and trimmed controller");
                check(spec.getAsJsonObject("counts").get(".").getAsInt() == 2733987
                        && spec.getAsJsonObject("counts").get(" ").getAsInt() == 267175
                        && spec.getAsJsonObject("bindings").getAsJsonObject(".").get("mode").getAsString().equals("air")
                        && spec.getAsJsonObject("bindings").getAsJsonObject(" ").get("mode").getAsString().equals("any"),
                        "DF-3 required air and wildcard cells");
            }
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            String resource = name.equals("dragon_field_proliferation_core") ? "dragonfieldproliferationcorestructure" : name;
            StructureReview.verify(name, spec, root.resolve(resource + ".pattern.gz"));
            if (isDragon) {
                var review = hollow.getAsJsonObject("/data/gtl_enhancedcore/structures/" + resource + ".pattern.gz");
                check(review.get("removed").getAsInt() == 0 && review.get("sourceSha256").equals(spec.get("sha256"))
                        && review.get("optimizedSha256").equals(spec.get("sha256"))
                        && Files.mismatch(root.resolve(resource + ".pattern.gz"), root.resolve("hollow/" + resource + ".pattern.gz")) == -1,
                        "DF-3 exact hollow copy");
            }
            byte[] payload;
            try (var input = new java.util.zip.GZIPInputStream(Files.newInputStream(root.resolve(resource + ".pattern.gz")))) { payload=input.readAllBytes(); }
            check(java.util.HexFormat.of().formatHex(digest.digest(payload)).equals(spec.get("sha256").getAsString()), name + " exact geometry hash");
            var counts = new java.util.HashMap<String,Integer>();
            String[] rows = new String(payload, java.nio.charset.StandardCharsets.US_ASCII).split("\n");
            for (int i=1;i<rows.length;i++) for (char symbol : rows[i].toCharArray()) counts.merge(String.valueOf(symbol),1,Integer::sum);
            check(counts.get("C") == 1 && counts.get("X") == expected[3], name + " unique controller and ports");
            check(counts.keySet().equals(spec.getAsJsonObject("bindings").keySet()), name + " complete used palette");
            for (var count : counts.entrySet()) check(spec.getAsJsonObject("counts").get(count.getKey()).getAsInt()==count.getValue(), name + " exact palette counts");
        }
        return checks;
    }
    private static String method(String source, String name) {
        int start = source.indexOf(" " + name + "(");
        int end = source.indexOf("public static ", start + 1);
        return source.substring(start, end < 0 ? source.length() : end);
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}

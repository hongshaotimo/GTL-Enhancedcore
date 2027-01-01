package com.gtl.enhancedcore;

import com.google.gson.JsonParser;
import com.gtl.enhancedcore.common.structure.StructureData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Locks the imported schematic and the requested hatch panel without starting Minecraft. */
final class LucidDragonStructureRegression {
    private static final Path STRUCTURES = Path.of("src/main/resources/data/gtl_enhancedcore/structures");
    private static int checks;

    static int run() throws Exception {
        var root = STRUCTURES.resolve("gtl");
        var spec = JsonParser.parseString(Files.readString(root.resolve("lucid_etchdreamer.json")))
                .getAsJsonObject().getAsJsonObject("lucid_etchdreamer");
        check(spec.get("namespace").getAsString().equals("gtladditions"), "lucid exact upstream ID");
        check(spec.getAsJsonArray("originalSize").toString().equals("[21,21,22]"), "lucid upstream shape guard");
        check(spec.get("hatchFallback").getAsString().equals("gtlcore:iridium_casing"),
                "lucid controller hatch replacement");
        check(spec.getAsJsonObject("bindings").getAsJsonObject("X").get("mode").getAsString().equals("hatch"),
                "lucid retains upstream hatch abilities");
        check(spec.getAsJsonObject("bindings").getAsJsonObject("X").get("fallback").getAsString()
                        .equals("gtlcore:iridium_casing"), "lucid hatch fallback binding");
        check(!spec.getAsJsonObject("bindings").getAsJsonObject("X").has("retainCasing")
                        && spec.getAsJsonObject("bindings").getAsJsonObject("X").get("block").getAsString()
                        .equals("gtlcore:iridium_casing"), "lucid empty hatch slots accept original casing");
        check(spec.getAsJsonObject("bindings").getAsJsonObject("P").get("mode").getAsString()
                        .equals("heating_coils"), "lucid coils retain native tier matching");
        check(spec.getAsJsonObject("bindings").getAsJsonObject("P").get("preview").getAsString()
                        .equals("kubejs:starmetal_coil_block"), "lucid preview retains schematic coil");
        check(spec.get("sourceSha256").getAsString().equals(sha256(Files.readAllBytes(
                Path.of("src/test/resources/structure-review/current/lucid_etchdreamer.schem")))), "lucid exact schematic input");
        byte[] payload;
        try (var input = new GZIPInputStream(Files.newInputStream(root.resolve("lucid_etchdreamer.pattern.gz")))) {
            payload = input.readAllBytes();
        }
        check(spec.get("sha256").getAsString().equals(sha256(payload)), "lucid generated geometry hash");
        List<String[]> aisles = read(root.resolve("lucid_etchdreamer.pattern.gz"));
        check(aisles.size() == 128 && aisles.stream().allMatch(a -> a.length == 203
                        && java.util.Arrays.stream(a).allMatch(row -> row.length() == 213))
                        && spec.get("sourceRevision").getAsString().equals("LED-1")
                        && sha256(payload).equals("957ded2b855ed8fe8bde7479a4b633a28f7eb593a33f664c21ac690807fc34b0"),
                "LED-1 published dimensions and geometry");
        int[] counts = new int[128];
        for (int z = 0; z < aisles.size(); z++) {
            for (int y = 0; y < aisles.get(z).length; y++) {
                String row = aisles.get(z)[y];
                for (int x = 0; x < row.length(); x++) {
                    char symbol = row.charAt(x);
                    counts[symbol]++;
                    if (symbol == 'C') check(x == 106 && y == 22 && z == 127, "lucid controller anchor");
                    if (symbol == 'X') check(z == 127 && Math.abs(x - 106) <= 5 && Math.abs(y - 22) <= 5
                            && Math.abs(x - 106) + Math.abs(y - 22) <= 8 && !(x == 106 && y == 22), "lucid hatch positions stay on the 11x11 front panel");
                }
            }
        }
        check(counts['C'] == 1 && counts['X'] == 108 && counts['P'] == 5536,
                "lucid controller, hatch panel and coil positions retained");
        for (int c = 0; c < counts.length; c++) if (counts[c] > 0)
            check(spec.getAsJsonObject("bindings").has(String.valueOf((char) c)),
                    "lucid every symbol has a runtime predicate");

        List<String[]> dragon = read(STRUCTURES.resolve("dragonfieldproliferationcorestructure.pattern.gz"));
        check(dragon.size() == 114 && dragon.stream().allMatch(a -> a.length == 108
                        && java.util.Arrays.stream(a).allMatch(row -> row.length() == 249)),
                "dragon current schematic dimensions");
        int dragonHatches = 0;
        for (int z = 0; z < dragon.size(); z++) {
            for (int y = 0; y < dragon.get(z).length; y++) {
                String row = dragon.get(z)[y];
                for (int x = 0; x < row.length(); x++) if (row.charAt(x) == 'X') {
                    dragonHatches++;
                    check(z == 106 && Math.abs(x - 124) <= 2 && Math.abs(y - 5) <= 2,
                            "Every dragon hatch stays within the 5x5 controller panel");
                }
            }
        }
        check(dragonHatches == 24, "dragon reviewed schematic marks 24 hatch slots");
        check(dragon.get(106)[5].charAt(124) == 'C', "dragon MIN_Z controller anchor");
        return checks;
    }

    private static List<String[]> read(Path path) throws Exception {
        List<String[]> aisles = new ArrayList<>();
        StructureData.read(Files.newInputStream(path)).forEachAisle(aisles::add);
        return aisles;
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}

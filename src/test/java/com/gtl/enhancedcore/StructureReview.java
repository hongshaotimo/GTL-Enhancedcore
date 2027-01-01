package com.gtl.enhancedcore;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.GZIPInputStream;

/** Independent WorldEdit / 7.8.24 comparison and retained Forge observations. See structure-review/README.md. */
final class StructureReview {
    static final Path ROOT = Path.of("src/test/resources/structure-review");
    static final Path LEGACY = ROOT.resolve("ae9c871");
    static final JsonObject BOOK = load();

    static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static JsonObject load() {
        try {
            String text = Files.readString(ROOT.resolve("review.json")).replace("\r\n", "\n");
            require(hash(text.getBytes(StandardCharsets.UTF_8)).equals(
                    "9e81eaaff628627aaa46faf7d8b3dc6a861f432c728ba74e228da6501e175748"), "review receipt");
            return JsonParser.parseString(text).getAsJsonObject();
        } catch (Exception ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    static Set<String> ids(String file) {
        Set<String> result = new TreeSet<>();
        for (var id : BOOK.getAsJsonObject("manifestIds").getAsJsonArray(file))
            require(result.add(id.getAsString()), "duplicate reviewed id in " + file);
        return result;
    }

    static JsonObject evidence(String name) {
        return BOOK.getAsJsonObject("structures").getAsJsonObject(name);
    }

    static JsonObject verify(String name, JsonObject spec, Path pattern) throws Exception {
        var e = evidence(name);
        require(e != null && hash(spec.toString().getBytes(StandardCharsets.UTF_8))
                .equals(e.get("specSha256").getAsString()), name + " released specification");
        require(spec.get("sourceSha256").equals(e.get("sourceSha256"))
                && hash(Files.readAllBytes(Path.of(e.get("input").getAsString()))).equals(e.get("sourceSha256").getAsString()),
                name + " WorldEdit source");
        require(hash(Files.readAllBytes(pattern)).equals(e.get("gzipSha256").getAsString()), name + " compressed grid");
        try (var in = new GZIPInputStream(Files.newInputStream(pattern))) {
            require(hash(in.readAllBytes()).equals(e.get("payloadSha256").getAsString()), name + " decompressed grid");
        }
        boolean compressed = Set.of("biological_simulation_laboratory", "petrochemical_plant", "lanthanide_refining_hub").contains(name);
        require(spec.get("sha256").equals(e.get(compressed ? "gzipSha256" : "payloadSha256"))
                && (!compressed || spec.get("rawPatternSha256").equals(e.get("payloadSha256"))), name + " digest convention");
        return e;
    }

    static boolean offers(JsonObject evidence, String symbol, String block) {
        return evidence.getAsJsonObject("candidates").getAsJsonArray(symbol).contains(new com.google.gson.JsonPrimitive(block));
    }

    private static void require(boolean valid, String detail) {
        if (!valid) throw new AssertionError(detail);
    }
}

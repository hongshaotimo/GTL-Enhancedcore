package com.gtl.enhancedcore.common.structure;

import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;

/** An exact cache of shipped native hollow results, not a new source of geometry or binding rules. */
final class OfflineNativeHollowing {
    private static final String ROOT = "/data/gtl_enhancedcore/structures/native-hollow-cache/";
    private static final int MASK_MAGIC = 0x4e484d31;
    private static final int[] UNCHANGED = {};
    private static final Set<ResourceLocation> USED = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> BAD_INDEX = ConcurrentHashMap.newKeySet();

    private record Entry(String fingerprint, String file, String maskSha256, int count,
                         int width, int height, int depth) {
        boolean fits(int w, int h, int d) { return width == w && height == h && depth == d; }
    }

    private static final class Catalogue {
        private static final Map<ResourceLocation, List<Entry>> ENTRIES = read();
    }

    private OfflineNativeHollowing() {}

    static boolean used(ResourceLocation id) { return USED.contains(id); }

    /** Null means an unreviewed result; caller retains the original checked native path. */
    static int[] positions(ResourceLocation id, TraceabilityPredicate[][][] pattern, int[][] repetitions,
                           int width, int height, int depth, Predicate<TraceabilityPredicate> opaque) {
        var layouts = Catalogue.ENTRIES.get(id);
        if (layouts == null || BAD_INDEX.contains(id)) return null;
        if (layouts.stream().noneMatch(entry -> entry.fits(width, height, depth))) return null;
        var classifier = new IdentityHashMap<TraceabilityPredicate, Boolean>();
        var rows = new IdentityHashMap<TraceabilityPredicate[], byte[]>();
        var digest = digest();
        integer(digest, width);
        integer(digest, height);
        integer(digest, depth);
        for (int[] repeat : repetitions) {
            integer(digest, repeat[0]);
            integer(digest, repeat[1]);
        }
        for (var aisle : pattern) {
            if (aisle.length != height) return null;
            for (var row : aisle) {
                if (row.length != width) return null;
                var packed = rows.get(row);
                if (packed == null) {
                    packed = new byte[(width + 7) >>> 3];
                    for (int x = 0; x < width; x++) {
                        var rule = row[x];
                        var value = classifier.get(rule);
                        if (value == null) {
                            value = opaque.test(rule);
                            classifier.put(rule, value);
                        }
                        if (value) packed[x >>> 3] |= (byte) (1 << (x & 7));
                    }
                    rows.put(row, packed);
                }
                digest.update(packed);
            }
        }
        var fingerprint = HexFormat.of().formatHex(digest.digest());
        for (var cached : layouts) {
            if (!cached.fits(width, height, depth) || !cached.fingerprint.equals(fingerprint)) continue;
            try {
                var result = cached.count == 0 ? UNCHANGED : readMask(cached, pattern, rows);
                USED.add(id);
                return result;
            } catch (IOException | RuntimeException failure) {
                if (BAD_INDEX.add(id))
                    GTLEnhancedcore.LOGGER.warn("Ignoring invalid offline native hollow index for {}", id, failure);
                return null;
            }
        }
        return null;
    }

    private static int[] readMask(Entry entry, TraceabilityPredicate[][][] pattern,
                                  IdentityHashMap<TraceabilityPredicate[], byte[]> rows) throws IOException {
        int volume = entry.width * entry.height * entry.depth;
        if (entry.count > volume) throw new IOException("Native hollow index exceeds volume");
        int bytes = 8 + 4 * entry.count;
        try (var raw = OfflineNativeHollowing.class.getResourceAsStream(ROOT + entry.file)) {
            if (raw == null) throw new IOException("Missing native hollow index");
            try (var compressed = new GZIPInputStream(raw)) {
                byte[] payload = compressed.readNBytes(bytes);
                if (payload.length != bytes || compressed.read() != -1
                        || !entry.maskSha256.equals(HexFormat.of().formatHex(digest().digest(payload))))
                    throw new IOException("Native hollow payload differs from the checked build");
                try (var in = new DataInputStream(new ByteArrayInputStream(payload))) {
                    if (in.readInt() != MASK_MAGIC || in.readInt() != entry.count)
                        throw new IOException("Invalid native hollow header");
                    int[] result = new int[entry.count];
                    int prev = -1, layerSize = entry.height * entry.width;
                    for (int i = 0; i < result.length; i++) {
                        int next = in.readInt();
                        if (next <= prev || next >= volume) throw new IOException("Unsorted native hollow positions");
                        int z = next / layerSize, y = (next / entry.width) % entry.height, x = next % entry.width;
                        if ((rows.get(pattern[z][y])[x >>> 3] & (1 << (x & 7))) == 0)
                            throw new IOException("Native hollow position is not an eligible solid");
                        result[i] = prev = next;
                    }
                    return result;
                }
            }
        }
    }

    private static Map<ResourceLocation, List<Entry>> read() {
        try (var in = OfflineNativeHollowing.class.getResourceAsStream(ROOT + "manifest.json")) {
            if (in == null) return Map.of();
            var manifest = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (manifest.get("schema").getAsInt() != 1) throw new IOException("Unknown native hollow index schema");
            var table = new HashMap<ResourceLocation, List<Entry>>();
            for (var row : manifest.getAsJsonObject("entries").entrySet()) {
                var id = new ResourceLocation(row.getKey());
                var layouts = new java.util.ArrayList<Entry>();
                if (row.getValue().getAsJsonArray().size() > 64) throw new IOException("Too many native hollow layouts");
                for (var item : row.getValue().getAsJsonArray()) {
                    var v = item.getAsJsonObject();
                    var shape = v.getAsJsonArray("shape");
                    var value = new Entry(v.get("fingerprint").getAsString(),
                            v.get("path").getAsString(), v.get("maskSha256").getAsString(),
                            v.get("count").getAsInt(), shape.get(0).getAsInt(),
                            shape.get(1).getAsInt(), shape.get(2).getAsInt());
                    if (!value.file.matches("[a-z0-9_./-]+\\.mask\\.gz") || value.file.contains("/") || value.file.contains("..")
                            || !value.fingerprint.matches("[0-9a-f]{64}") || !value.maskSha256.matches("[0-9a-f]{64}")
                            || value.count < 0 || value.width < 1 || value.height < 1 || value.depth < 1
                            || (long)value.width * value.height * value.depth > 10_000_000L)
                        throw new IOException("Invalid native hollow entry: " + id);
                    layouts.add(value);
                }
                table.put(id, List.copyOf(layouts));
            }
            return Map.copyOf(table);
        } catch (IOException | RuntimeException failure) {
            GTLEnhancedcore.LOGGER.warn("Ignoring invalid offline native hollow catalogue", failure);
            return Map.of();
        }
    }

    private static void integer(MessageDigest digest, int value) {
        digest.update((byte)(value >>> 24));
        digest.update((byte)(value >>> 16));
        digest.update((byte)(value >>> 8));
        digest.update((byte)value);
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossibility) {
            throw new IllegalStateException(impossibility);
        }
    }
}

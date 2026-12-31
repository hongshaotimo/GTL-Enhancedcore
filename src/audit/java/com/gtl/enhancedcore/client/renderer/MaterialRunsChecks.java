package com.gtl.enhancedcore.client.renderer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.ZipFile;

/** Verifies an old/new pair of cumulative JARs and exercises the bounded RLE2 decoder without a GL context. */
public final class MaterialRunsChecks {
    private static final String DIR = "data/gtl_enhancedcore/formed-images/";
    private static final int LIMIT = 262144;
    private static final byte[] VALID_STEPS = {31, 1, 0};

    private MaterialRunsChecks() {}

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static byte[] entry(ZipFile jar, String name) throws IOException {
        try (var s = jar.getInputStream(jar.getEntry(DIR + name))) {
            return s.readAllBytes();
        }
    }

    private static Map<String, String> aliases(ZipFile jar) throws IOException {
        var out = new LinkedHashMap<String, String>();
        for (String row : new String(entry(jar, "index.tsv"), StandardCharsets.US_ASCII).split("\n")) {
            String[] pair = row.split("\t");
            check(pair.length == 2 && out.putIfAbsent(pair[0], pair[1]) == null, "Duplicate or broken alias");
        }
        return out;
    }

    private static void compare(String before, String after) throws Exception {
        var seen = new HashSet<String>();
        int paths = 0;
        long pixels = 0;
        try (var original = new ZipFile(before); var revised = new ZipFile(after)) {
            var old = aliases(original);
            var current = aliases(revised);
            check(old.keySet().equals(current.keySet()), "Missing material alias");
            int[] stable = new int[LIMIT];
            for (var row : old.entrySet()) {
                String key = row.getKey(), previous = row.getValue(), now = current.get(key);
                if (!previous.endsWith(".rle")) {
                    check(previous.equals(now), key);
                    continue;
                }
                paths++;
                if (!seen.add(previous + now)) continue;
                var a = entry(original, previous);
                var b = entry(revised, now);
                check(a[3] == '1' && b[3] == '2', "Wrong material version");
                var src = MaterialRuns.read(new ByteArrayInputStream(a), previous);
                int count = src.width() * src.height();
                System.arraycopy(src.rgba(), 0, stable, 0, count);
                var dst = MaterialRuns.read(new ByteArrayInputStream(b), now);
                check(src.width() == dst.width() && src.height() == dst.height(), "Changed size");
                check(Arrays.equals(stable, 0, count, dst.rgba(), 0, count), key);
                pixels += count;
            }
        }
        check(!seen.isEmpty() && paths >= seen.size(), "No material maps found");
        System.out.println("maps=" + seen.size() + " aliases=" + paths + " pixels=" + pixels);
    }

    private static byte[] blob(byte[] tokens) throws IOException {
        var bytes = new ByteArrayOutputStream();
        bytes.write(ByteBuffer.allocate(13).putInt(0x524c4532).putShort((short) 1)
                .putShort((short) 1).putInt(0x12345678).put((byte) 1).array());
        try (var zip = new DeflaterOutputStream(bytes)) {
            zip.write(tokens);
        }
        return bytes.toByteArray();
    }

    private static MaterialRuns.Frame read(byte[] encoded) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded));
        return MaterialRuns.read(new ByteArrayInputStream(encoded), hash + ".rle");
    }

    private static void reject(byte[] corrupt) throws Exception {
        try {
            read(corrupt);
            throw new AssertionError("Accepted corrupt stream");
        } catch (IOException expected) {
            check(read(blob(VALID_STEPS)).rgba()[0] == 0x78563412, "Decoder not reset after failure");
        }
    }

    private static void bounds() throws Exception {
        byte[] ok = blob(VALID_STEPS);
        reject(Arrays.copyOf(ok, ok.length - 1));
        reject(Arrays.copyOf(ok, ok.length + 1));
        reject(blob(new byte[0]));
        reject(blob(new byte[LIMIT + 1]));
        reject(blob(new byte[]{31, 1, 0, 0}));
        reject(blob(new byte[]{31, 1}));
        reject(blob(new byte[]{31, 2, 0}));
        reject(blob(new byte[]{31, 1, 1}));
        reject(new byte[131072]);
        byte[] b = ok.clone();
        b[b.length - 1] ^= 1;
        reject(b);
        b = ok.clone();
        b[3] = '9';
        reject(b);
        b = ok.clone();
        b[12] = 0;
        reject(b);
        b = ok.clone();
        b[4] = 8;
        reject(b);
        try {
            MaterialRuns.read(new ByteArrayInputStream(ok), "0".repeat(64) + ".rle");
            throw new AssertionError("Accepted bad digest");
        } catch (IOException expected) {
            check(read(ok).rgba()[0] == 0x78563412, "Digest error poisoned decoder");
        }
        MaterialRuns.releaseThread();
        MaterialRuns.releaseThread();
        check(read(ok).rgba()[0] == 0x78563412, "Failed to reopen decoder");
        System.out.println("invalid=14 recovery=PASS release=PASS");
    }

    public static void main(String[] args) throws Exception {
        try {
            bounds();
            if (args.length == 2) compare(args[0], args[1]);
            else if (args.length != 0) throw new IllegalArgumentException("Expected old and new JARs");
        } finally {
            MaterialRuns.releaseThread();
        }
    }
}

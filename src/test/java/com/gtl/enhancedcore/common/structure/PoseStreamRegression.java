package com.gtl.enhancedcore.common.structure;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;

/** Compare release classpath collision poses against the authored, unmodified geometry. */
public final class PoseStreamRegression {
    private static final String ROOT = "assets/gtl_enhancedcore/models/formed/";
    private static final String FURNACE_LOCK = "large_furnace_lock.bin.gz";
    private PoseStreamRegression() {}

    // LargeFurnaceDoorRenderer reads a static LF01 triangle mesh, not an SHM1 pose stream.
    private static int verifyFurnaceLock() throws Exception {
        String path = "/" + ROOT + FURNACE_LOCK;
        try (var bytes = PoseStreamRegression.class.getResourceAsStream(path)) {
            if (bytes == null || !Arrays.equals(bytes.readAllBytes(),
                    Files.readAllBytes(Path.of("src/main/resources", ROOT, FURNACE_LOCK))))
                throw new AssertionError("LF01 packaged mesh: " + path);
        }
        if (PoseStreamRegression.class.getResource(path.replace(".bin.gz", ".pose.gz")) != null)
            throw new AssertionError("Unexpected pose companion for " + path);
        try (var mesh = new DataInputStream(new GZIPInputStream(PoseStreamRegression.class.getResourceAsStream(path)))) {
            if (mesh.readInt() != 0x4c463031) throw new AssertionError("LF01 header: " + path);
            int count = mesh.readUnsignedShort();
            if (count == 0 || count > 512) throw new AssertionError("LF01 triangle count: " + count);
            for (int i = 0; i < count; i++) {
                mesh.skipNBytes(3); // RGB, then one normal and three XYZ vertices
                for (int j = 0; j < 12; j++) {
                    if (!Float.isFinite(mesh.readFloat())) throw new AssertionError("LF01 triangle: " + i);
                }
            }
            if (mesh.read() != -1) throw new AssertionError("Trailing LF01 data: " + path);
            return count + 5;
        }
    }

    // ORE2 uses pivoted groups, no SHM1 track table. Check the actual renderer layout
    // and compare the complete uncompressed bytes through the classpath reader.
    private static int verifyOre(Path file, String path) throws IOException {
        if (PoseStreamRegression.class.getResource(path.replace(".bin.gz", ".pose.gz")) != null)
            throw new AssertionError("Unexpected ORE2 pose: " + path);
        try (var source = new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file)));
             var decoded = ModelPoseStream.open(path)) {
            byte[] expected = new byte[65536], actual = new byte[65536];
            for (int n; (n = source.read(expected)) != -1; ) {
                decoded.readFully(actual, 0, n);
                if (!Arrays.equals(expected, 0, n, actual, 0, n)) throw new AssertionError("ORE2 mismatch: " + path);
            }
            if (decoded.read() != -1) throw new AssertionError("Trailing ORE2 bytes: " + path);
        }
        try (var raw = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            if (raw.readInt() != 0x4f524532) throw new AssertionError("ORE2 signature: " + path);
            int groups = raw.readUnsignedShort();
            if (groups < 1 || groups > 16) throw new AssertionError("ORE2 group count: " + path);
            for (int i = 0; i < groups; i++) {
                if (!(Math.abs(raw.readFloat()) <= 64 && Math.abs(raw.readFloat()) <= 69
                        && Math.abs(raw.readFloat()) <= 133 && raw.readUnsignedByte() <= 5))
                    throw new AssertionError("ORE2 pivot: " + path);
                int nv = raw.readInt(), ni = raw.readInt();
                if (nv < 1 || nv > 2_000_000 || ni < 1 || ni > 6_000_000 || ni % 3 != 0)
                    throw new AssertionError("ORE2 geometry: " + path);
                raw.skipNBytes(24L + nv * 28L + ni * 4L);
            }
            if (raw.read() != -1) throw new AssertionError("Trailing ORE2 data: " + path);
            return 6 + groups * 2;
        }
    }

    public static int run() throws Exception {
        int checks = verifyFurnaceLock(), indexed = 0, fallback = 0, ore = 0, retired = 0;
        try (var paths = Files.list(Path.of("src/main/resources", ROOT))) {
            for (Path file : paths.filter(p -> p.getFileName().toString().endsWith(".bin.gz")).sorted().toList()) {
                if (file.getFileName().toString().equals(FURNACE_LOCK)) continue;
                String path = "/" + ROOT + file.getFileName();
                // SPQ4 is an authoring relic. The released collider is SPC-21.
                if (file.getFileName().toString().equals("super_particle_collider_spq4.bin.gz")) {
                    String digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                            .digest(Files.readAllBytes(file)));
                    if (!digest.equals("d697579f5e797a27592269a3a0077ed1d341047cdc2a7d06897ea0e1d6688f3c")
                            || !Files.readAllLines(Path.of("src/pack/retired-resources.txt")).contains(path.substring(1))
                            || PoseStreamRegression.class.getResource(path) != null
                            || PoseStreamRegression.class.getResource(path.replace(".bin.gz", ".pose.gz")) != null)
                        throw new AssertionError("Retired SPQ4 source or runtime leak: " + path);
                    retired++;
                    checks += 4;
                    continue;
                }
                if (file.getFileName().toString().matches("me_ore_processing_center_[1-5][.]bin[.]gz")) {
                    checks += verifyOre(file, path);
                    ore++;
                    continue;
                }
                try (var raw = new DataInputStream(new BufferedInputStream(
                        new GZIPInputStream(Files.newInputStream(file), 32768)));
                     var pose = ModelPoseStream.open(path)) {
                    if (raw.readInt() != 0x53484d31 || pose.readInt() != 0x53484d31) throw new AssertionError(path);
                    int count = raw.readUnsignedShort(), fixed = raw.readUnsignedShort(), animated = raw.readUnsignedShort();
                    if (count != pose.readUnsignedShort() || fixed != pose.readUnsignedShort()
                            || animated != pose.readUnsignedShort()) throw new AssertionError("Pose header: " + path);
                    boolean simple = fixed > 0 && animated > 0 && fixed + animated == count;
                    var companion = PoseStreamRegression.class.getResource(path.replace(".bin.gz", ".pose.gz"));
                    if ((companion != null) != simple) throw new AssertionError("Pose companion: " + path);
                    if (simple) indexed++; else fallback++;
                    checks += 3;
                    for (int i = 0; i < count; ++i) {
                        int nv = raw.readInt(), ni = raw.readInt();
                        if (nv != pose.readInt() || ni != pose.readInt()) throw new AssertionError("Pose mesh: " + path + " #" + i);
                        raw.skipNBytes(24L + nv * 28L + ni * 4L);
                        pose.skipGeometry(nv, ni);
                        checks++;
                    }
                    if (!Arrays.equals(raw.readAllBytes(), pose.readAllBytes())) throw new AssertionError("Pose timeline: " + path);
                    checks++;
                }
            }
        }
        if (retired != 1 || indexed + fallback + ore + 1 != 121)
            throw new AssertionError("Expected 121 shipped meshes and one retired SPQ4");
        if (ore != 5) throw new AssertionError("Expected five ORE2 tiers");
        if (indexed == 0 || fallback == 0) throw new AssertionError("Need compact and legacy pose coverage");
        return checks + 1;
    }
}

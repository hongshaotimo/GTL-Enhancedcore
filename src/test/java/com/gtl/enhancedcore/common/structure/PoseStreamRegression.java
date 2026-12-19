package com.gtl.enhancedcore.common.structure;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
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

    public static int run() throws Exception {
        int checks = verifyFurnaceLock(), indexed = 0, fallback = 0;
        try (var paths = Files.list(Path.of("src/main/resources", ROOT))) {
            for (Path file : paths.filter(p -> p.getFileName().toString().endsWith(".bin.gz")).sorted().toList()) {
                if (file.getFileName().toString().equals(FURNACE_LOCK)) continue;
                String path = "/" + ROOT + file.getFileName();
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
        if (indexed == 0 || fallback == 0) throw new AssertionError("Need compact and legacy pose coverage");
        return checks + 1;
    }
}

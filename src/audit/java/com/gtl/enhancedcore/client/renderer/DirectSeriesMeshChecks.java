package com.gtl.enhancedcore.client.renderer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Random;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipFile;

/** Offline only. Pass the production jar as the first argument. */
public final class DirectSeriesMeshChecks {
    private DirectSeriesMeshChecks() {}

    public static void main(String[] args) throws Exception {
        try (var jar = new ZipFile(args[0])) {
            model(jar, "fusion_reactor_series", 2_200_000, 7_929_350, 13, 180_504,
                    "674609f4ca1494f9251131481872861518590b496519ebee9e8d869e5a2d00b7");
            model(jar, "compressed_fusion_reactor_series", 2_100_000, 7_563_406, 17, 178_264,
                    "2068e09f2190a793fe958372e1cc7f59c5deee6ee8c0c6977c3227c3a0fa9a0a");
        }
        byte[] plain = new byte[32773];
        new Random(20261227).nextBytes(plain);
        var sink = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(sink)) { gzip.write(plain); }
        byte[] packed = sink.toByteArray();
        int cap = packed.length, size = plain.length;
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(plain));
        DirectSeriesMeshIntegrity.Reader all = in -> in.transferTo(OutputStream.nullOutputStream());
        check(packed, cap, size, sha, all, null);
        check(packed, cap, size, sha, in -> in.skipNBytes(size), null);
        check(packed, cap, size, sha, in -> in.skipNBytes(size - 1), IOException.class);
        check(packed, cap, size, "0".repeat(64), all, IOException.class);
        check(packed, cap, size - 1, sha, all, IOException.class);
        check(packed, cap, size + 1, sha, all, IOException.class);
        check(packed, cap - 1, size, sha, all, IOException.class);
        check(Arrays.copyOf(packed, cap + 8192), cap + 4096, size, sha, all, IOException.class);
        check(Arrays.copyOf(packed, cap - 1), cap, size, sha, all, IOException.class);
        check(new byte[2], cap, size, sha, all, IOException.class);
        check(packed, cap, size, sha, in -> {
            in.readInt();
            throw new InterruptedIOException("cancelled");
        }, InterruptedIOException.class);
        System.out.println("PASS series meshes, stream limits, digest, cancellation and closure");
    }

    private static void model(ZipFile jar, String name, int cap, int size, int groups, int faces, String sha)
            throws IOException {
        var entry = jar.getEntry("assets/gtl_enhancedcore/models/formed/" + name + ".bin.gz");
        DirectSeriesMeshIntegrity.read(jar.getInputStream(entry), cap, size, sha, in -> {
            if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != groups
                    || in.readUnsignedShort() != groups || in.readUnsignedShort() != 0)
                throw new AssertionError(name + " header");
            byte[] scratch = new byte[65536];
            int total = 0;
            for (int i = 0; i < groups; i++) {
                int vertices = in.readInt(), indices = in.readInt();
                for (int j = 0; j < 6; j++) if (!Float.isFinite(in.readFloat())) throw new AssertionError(name);
                total += indices / 3;
                for (int left = vertices * 28 + indices * 4; left > 0; left -= scratch.length)
                    in.readFully(scratch, 0, Math.min(left, scratch.length));
            }
            if (total != faces) throw new AssertionError(name + " faces");
        });
    }

    private static void check(byte[] bytes, int cap, int size, String sha, DirectSeriesMeshIntegrity.Reader reader,
                              Class<? extends IOException> expected) throws IOException {
        var source = new ByteArrayInputStream(bytes) {
            int closed;
            @Override public void close() { closed++; }
        };
        try {
            DirectSeriesMeshIntegrity.read(source, cap, size, sha, reader);
            if (expected != null) throw new AssertionError("Accepted invalid stream");
        } catch (IOException failure) {
            if (expected == null || !expected.isInstance(failure)) throw failure;
        } finally {
            if (source.closed != 1) throw new AssertionError("Resource closed " + source.closed + " times");
        }
    }
}

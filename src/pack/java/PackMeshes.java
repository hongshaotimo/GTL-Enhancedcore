import com.gtl.enhancedcore.common.structure.PackedShm;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Build-time only. Preserve the original SHM1 payload, including signed zeroes and material masks. */
public final class PackMeshes {
    private static final int BLOCK = 16_384;
    // These existing loaders validate the complete authored gzip container.
    // Still generate pose indexes and verify the underlying SHM1 like every other mesh.
    private static final Set<String> SIGNED_GZIP = Set.of(
            "super_particle_collider_spq4.bin.gz",
            "mega_alloy_blast_smelter.bin.gz",
            "mega_blast_furnace.bin.gz",
            "neutron_control_factory_sq1.bin.gz");
    private static final VarHandle WORD = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private final byte[] row = new byte[BLOCK * 28], columns = new byte[BLOCK * 28];
    private final byte[] trial = new byte[BLOCK * 4], compressed = new byte[BLOCK * 4 + 256];
    private final Deflater estimate = new Deflater(3, true);

    private static void raw(DataOutputStream out, byte[] data, int size) throws IOException {
        out.writeByte(0);
        out.writeShort(size);
        out.write(data, 0, size);
    }

    private int encode(int mode, int stride, int count, int column) {
        int previous = 0;
        for (int word = 0, at = column * 4; word < count; word++, at += stride * 4) {
            int value = (int) WORD.get(row, at);
            if ((mode & 1) != 0) {
                int delta = value - previous;
                previous = value;
                value = (delta << 1) ^ (delta >> 31);
            }
            if ((mode & 2) == 0) WORD.set(trial, word * 4, value);
            else {
                trial[word] = (byte) value;
                trial[word + count] = (byte) (value >>> 8);
                trial[word + count * 2] = (byte) (value >>> 16);
                trial[word + count * 3] = (byte) (value >>> 24);
            }
        }
        return count * 4;
    }

    private void block(DataInputStream in, DataOutputStream out, int stride, int count) throws IOException {
        while (count > 0) {
            int n = Math.min(BLOCK, count);
            in.readFully(row, 0, n * stride * 4);
            int flags = 0;
            for (int col = 0; col < stride; ++col) {
                int best = Integer.MAX_VALUE, mode = 0;
                for (int test = 0; test < 4; ++test) {
                    int length = encode(test, stride, Math.min(n, 4096), col);
                    estimate.reset();
                    estimate.setInput(trial, 0, length);
                    estimate.finish();
                    int cost = estimate.deflate(compressed);
                    if (cost < best) {
                        best = cost;
                        mode = test;
                    }
                }
                flags |= mode << (col * 2);
                int length = encode(mode, stride, n, col);
                System.arraycopy(trial, 0, columns, col * length, length);
            }
            out.writeByte(stride);
            out.writeShort(n);
            out.writeShort(flags);
            out.write(columns, 0, n * stride * 4);
            count -= n;
        }
    }

    // ORE2 groups have a 13-byte drive prefix followed by the same mesh layout as SHM1.
    private void ore(DataInputStream in, Path target) throws IOException {
        in.readFully(row, 0, 6);
        if ((int) WORD.get(row, 0) != 0x3245524f) throw new IOException("Expected ORE2");
        int count = (row[4] & 255) << 8 | (row[5] & 255);
        if (count == 0 || count > 16) throw new IOException("Bad ORE2 group count");
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(target), 32768))) {
            out.writeInt(0x53485031);
            raw(out, row, 6);
            for (int i = 0; i < count; i++) {
                in.readFully(row, 0, 45);
                int vertices = Integer.reverseBytes((int) WORD.get(row, 13));
                int indices = Integer.reverseBytes((int) WORD.get(row, 17));
                if (vertices <= 0 || vertices > 2_000_000 || indices <= 0 || indices > 6_000_000 || indices % 3 != 0)
                    throw new IOException("Bad ORE2 group " + i);
                raw(out, row, 45);
                block(in, out, 7, vertices);
                block(in, out, 1, indices);
            }
            if (in.read() != -1) throw new IOException("Trailing ORE2 data");
            out.writeByte(255);
        }
    }

    private boolean shm(DataInputStream in, Path source, Path target) throws IOException {
        // CAL2 shares the SHM1 mesh payload. Its shorter header is followed by
        // a node hierarchy instead of a server collision pose track.
        boolean cal = source.getFileName().toString().equals("create_aggregation.cal.gz");
        int header = cal ? 8 : 10;
        in.readFully(row, 0, header);
        Path companion = target.resolveSibling(target.getFileName().toString().replace(".bin.gz", ".pose.gz"));
        // Other formats pass through unchanged.
        if ((int) WORD.get(row, 0) != (cal ? 0x324c4143 : 0x314d4853)) {
            if (!cal) Files.deleteIfExists(companion); // generated output from a previous simple rig
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            return false;
        }
        int meshes = ((row[4] & 255) << 8) | (row[5] & 255);
        // A simple SHM1 rig has a fixed prefix, then exactly one track per moving
        // mesh. Server-side collision needs the original counts and pose samples only.
        int fixed = ((row[6] & 255) << 8) | (row[7] & 255);
        int tracks = cal ? 0 : ((row[8] & 255) << 8) | (row[9] & 255);
        boolean simpleRig = fixed > 0 && tracks > 0 && fixed + tracks == meshes;
        if (!cal && !simpleRig) Files.deleteIfExists(companion); // stale generated companion on an incremental build
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(target), 32768));
             var pose = simpleRig ? new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(companion))) : null) {
            if (pose != null) {
                pose.writeInt(0x53504d31); // SPM1
                pose.write(row, 0, 10);
            }
            out.writeInt(0x53485031);
            raw(out, row, header);
            for (int i = 0; i < meshes; ++i) {
                in.readFully(row, 0, 32);
                int vertices = Integer.reverseBytes((int) WORD.get(row, 0));
                int indices = Integer.reverseBytes((int) WORD.get(row, 4));
                if (vertices <= 0 || vertices > 2_000_000 || indices <= 0 || indices > 6_000_000 || indices % 3 != 0) {
                    throw new IOException("Bad SHM1 mesh " + i + " in " + source);
                }
                raw(out, row, 32);
                if (pose != null) pose.write(row, 0, 8);
                block(in, out, 7, vertices);
                block(in, out, 1, indices);
            }
            for (int read; (read = in.readNBytes(row, 0, 65535)) > 0;) {
                raw(out, row, read);
                if (pose != null) pose.write(row, 0, read);
            }
            out.writeByte(255);
        }
        return true;
    }

    private void pack(Path source, Path target) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        Files.createDirectories(target.getParent());
        try (var gzip = new GZIPInputStream(Files.newInputStream(source), 32768);
             var in = new DataInputStream(new DigestInputStream(gzip, hash))) {
            if (source.getFileName().toString().matches("me_ore_processing_center_[1-5]\\.bin\\.gz")) {
                ore(in, target);
            } else if (!shm(in, source, target)) {
                return;
            }
        }
        byte[] expected = hash.digest();
        if (SIGNED_GZIP.contains(source.getFileName().toString()) || Files.size(target) >= Files.size(source))
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        try (var decoded = new DigestInputStream(PackedShm.open(Files.newInputStream(target)), hash)) {
            decoded.transferTo(OutputStream.nullOutputStream());
            if (!Arrays.equals(expected, hash.digest())) throw new IOException("Mesh lossless verification failed for " + source);
        }
        System.out.printf("%s %d %d %s%n", source.getFileName(), Files.size(source), Files.size(target), HexFormat.of().formatHex(expected));
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path output = Path.of(args[1]);
        if (root.toAbsolutePath().normalize().equals(output.toAbsolutePath().normalize()))
            throw new IllegalArgumentException("Packed outputs must be separate from the authored models");
        var encoder = new PackMeshes();
        try (var files = Files.list(root)) {
            for (Path source : files.filter(p -> p.toString().endsWith(".bin.gz")
                    || p.getFileName().toString().equals("create_aggregation.cal.gz")).sorted().toList()) {
                encoder.pack(source, output.resolve(source.getFileName()));
            }
        } finally {
            encoder.estimate.end();
        }
    }
}

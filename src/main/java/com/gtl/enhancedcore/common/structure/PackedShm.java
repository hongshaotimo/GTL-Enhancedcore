package com.gtl.enhancedcore.common.structure;

import io.airlift.compress.zstd.ZstdInputStream;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Lossless transport for SHM1, independent of GL and safe on the dedicated server.
 * One bounded block at a time: each vertex is still exactly seven little-endian
 * words, each index one. No float interpretation, resampling, or mesh reordering.
 * Legacy gzip streams (including resource-pack overrides and CTV1) pass through.
 */
public final class PackedShm extends InputStream {
    private static final int MAGIC = 0x53485031; // SHP1 inside gzip
    private static final int ZSTD = 0x53485a31; // SHZ1: gzip containing a verified Zstd frame of SHP1
    private static final int BLOCK = 16_384;
    private static final VarHandle WORD = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private final DataInputStream in;
    private final byte[] row = new byte[BLOCK * 28], lane = new byte[BLOCK * 4];
    private int pos, limit;
    private boolean ended;

    private PackedShm(DataInputStream in) { this.in = in; }

    // Zstd is for our own build output only. Resource packs can still supply SHM1 or SHP1.
    private static final class Bundled {
        static final Set<String> FRAMES = frames();
        private static Set<String> frames() {
            try (var in = PackedShm.class.getResourceAsStream("/data/gtl_enhancedcore/packed-meshes.sha256")) {
                if (in == null) return Set.of();
                return Set.copyOf(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII).lines().toList());
            } catch (IOException e) {
                return Set.of();
            }
        }
        static InputStream open(DataInputStream input) throws IOException {
            byte[] bytes = input.readNBytes((16 << 20) + 1);
            input.close();
            try {
                if (bytes.length > (16 << 20) ||
                        !FRAMES.contains(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))))
                    throw new IOException("Unrecognized compressed model");
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
            return new ZstdInputStream(new ByteArrayInputStream(bytes));
        }
    }

    /** Takes ownership of the supplied resource stream, even if header validation fails. */
    public static DataInputStream open(InputStream source) throws IOException {
        if (source == null) throw new FileNotFoundException("Missing compressed model resource");
        InputStream owned = source;
        try {
            owned = new GZIPInputStream(source, 32768);
            var data = new DataInputStream(new BufferedInputStream(owned, 32768));
            data.mark(4);
            int magic = data.readInt();
            if (magic == ZSTD) {
                owned = Bundled.open(data);
                data = new DataInputStream(new BufferedInputStream(owned, 32768));
                magic = data.readInt();
                if (magic != MAGIC) throw new IOException("Invalid SHZ1 payload");
            }
            if (magic == MAGIC) return new DataInputStream(new PackedShm(data));
            data.reset();
            return data;
        } catch (IOException | RuntimeException | LinkageError e) {
            try { owned.close(); } catch (IOException close) { e.addSuppressed(close); }
            throw e;
        }
    }

    // Data blocks: 0 = raw SHM1 header, bounds or animation; 1 = index; 7 = vertex.
    // Each 2-bit lane selector is [byte planes, zigzag-delta]; all operations wrap mod 2^32.
    private int next(long skip) throws IOException {
        if (ended) return -1;
        int stride = in.readUnsignedByte();
        if (stride == 255) {
            if (in.read() != -1) throw new IOException("Trailing data in packed mesh");
            ended = true;
            return -1;
        }
        int count = in.readUnsignedShort();
        if (count == 0 || stride != 0 && ((stride != 1 && stride != 7) || count > BLOCK)) {
            throw new IOException("Invalid packed mesh block");
        }
        int flags = stride == 0 ? 0 : in.readUnsignedShort();
        if ((flags >>> (stride * 2)) != 0) throw new IOException("Invalid packed mesh lane mode");
        int size = stride == 0 ? count : count * stride * 4;
        // Dedicated-server pose readers skip the mesh and only consume animation data.
        if (skip >= size) {
            in.skipNBytes(size);
            return size;
        }
        if (stride == 0) in.readFully(row, 0, size);
        else for (int column = 0; column < stride; ++column, flags >>>= 2) {
            in.readFully(lane, 0, count * 4);
            int previous = 0;
            for (int word = 0, at = column * 4; word < count; word++, at += stride * 4) {
                int value = (flags & 2) == 0 ? (int) WORD.get(lane, word * 4) :
                        (lane[word] & 255) | ((lane[word + count] & 255) << 8)
                                | ((lane[word + count * 2] & 255) << 16) | (lane[word + count * 3] << 24);
                if ((flags & 1) != 0) value = previous += (value >>> 1) ^ -(value & 1);
                WORD.set(row, at, value);
            }
        }
        pos = 0;
        limit = size;
        return 0;
    }

    @Override public int read() throws IOException {
        if (pos == limit && next(0) < 0) return -1;
        return row[pos++] & 255;
    }

    @Override public int read(byte[] dest, int offset, int length) throws IOException {
        Objects.checkFromIndexSize(offset, length, dest.length);
        if (length == 0) return 0;
        if (pos == limit && next(0) < 0) return -1;
        int count = Math.min(length, limit - pos);
        System.arraycopy(row, pos, dest, offset, count);
        pos += count;
        return count;
    }

    @Override public long skip(long n) throws IOException {
        if (n <= 0) return 0;
        if (pos == limit) {
            int skipped = next(n);
            if (skipped != 0) return Math.max(0, skipped);
        }
        int count = (int) Math.min(n, limit - pos);
        pos += count;
        return count;
    }

    @Override public void close() throws IOException { in.close(); }
}

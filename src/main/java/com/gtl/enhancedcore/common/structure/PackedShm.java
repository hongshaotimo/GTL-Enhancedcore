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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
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
    private static final int FRAMED = 0x53485a32; // SHZ2: ordered, individually verified Zstd frames
    private static final int BLOCK = 16_384;
    private static final VarHandle WORD = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private final DataInputStream in;
    private final boolean reusable;
    private Buffers buffers;
    private int pos, limit;
    private boolean ended;

    private static final class Buffers {
        // Only an idle pair may be cached. A nested or parallel stream gets its own.
        static final ThreadLocal<Buffers> IDLE = new ThreadLocal<>();
        final byte[] row = new byte[BLOCK * 28], lane = new byte[BLOCK * 4];
    }

    private PackedShm(DataInputStream in, boolean reusable) {
        this.in = in;
        this.reusable = reusable;
        Buffers idle = reusable ? Buffers.IDLE.get() : null;
        if (idle != null) Buffers.IDLE.set(null);
        buffers = idle == null ? new Buffers() : idle;
    }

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

    /** The directory pins the order, exact sizes and digests of a complete SHP1
     * sequence. Never hand bytes from a resource override to the Zstd decoder
     * before checking both the directory and the individual frame. */
    private static final class Frames extends InputStream {
        private static final int MAX_RAW = (8 << 20) - 64;
        private static final int MAX_CODED = (4 << 20) - 64;
        private static final int ENTRY = 40;
        private static final AtomicReference<Workspace> IDLE = new AtomicReference<>();

        private static final class Workspace {
            final FastFrame decoder = new FastFrame();
            byte[] encoded, decoded;

            // Grow geometrically. Leave room for the array header in a G1 region.
            private static byte[] reserve(byte[] bytes, int size) {
                if (bytes != null && bytes.length >= size) return bytes;
                int capacity = Math.max(65536, Integer.highestOneBit(size + 63) << 1);
                return new byte[capacity - 64];
            }
        }

        private final DataInputStream source;
        private final MessageDigest sha;
        private final byte[] directory;
        private final ByteBuffer table;
        private Workspace workspace;
        private int entry = 6, pos, limit;

        Frames(DataInputStream source) throws IOException {
            this.source = source;
            try {
                sha = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
            int count = source.readUnsignedShort();
            if (count == 0 || count > 64) throw new IOException("Bad mesh frame count");
            directory = new byte[6 + count * ENTRY];
            table = ByteBuffer.wrap(directory);
            table.putInt(FRAMED).putShort((short) count);
            source.readFully(directory, 6, count * ENTRY);
            if (!Bundled.FRAMES.contains(HexFormat.of().formatHex(sha.digest(directory))))
                throw new IOException("Unrecognized mesh directory");
            int raw = 0, coded = 0;
            while (table.hasRemaining()) {
                int n = table.getInt(), size = table.getInt();
                if (n <= 0 || n > MAX_CODED || size <= 0 || size > MAX_RAW)
                    throw new IOException("Bad mesh frame lengths");
                raw = Math.max(raw, size);
                coded = Math.max(coded, n);
                table.position(table.position() + 32);
            }
            // One idle workspace across server and client, independent leases for
            // concurrent or nested decodes. The cache never owns a resource stream.
            Workspace idle = IDLE.getAndSet(null);
            workspace = idle != null ? idle : new Workspace();
            workspace.encoded = Workspace.reserve(workspace.encoded, coded);
            workspace.decoded = Workspace.reserve(workspace.decoded, raw);
        }

        private boolean ready() throws IOException {
            if (pos < limit) return true;
            if (workspace == null || entry > directory.length) return false;
            if (entry == directory.length) {
                if (source.read() != -1) throw new IOException("Trailing compressed model data");
                entry++;
                return false;
            }
            int compressed = table.getInt(entry), expected = table.getInt(entry + 4);
            byte[] bytes = workspace.encoded;
            source.readFully(bytes, 0, compressed);
            sha.update(bytes, 0, compressed);
            if (!Arrays.equals(directory, entry + 8, entry + ENTRY, sha.digest(), 0, 32))
                throw new IOException("Unexpected mesh frame");
            int produced = workspace.decoder.decompress(bytes, 0, compressed, workspace.decoded, 0, expected);
            if (produced != expected) throw new IOException("Incomplete mesh frame");
            entry += ENTRY;
            pos = 0;
            limit = produced;
            return true;
        }

        @Override public int read() throws IOException {
            return ready() ? workspace.decoded[pos++] & 255 : -1;
        }

        @Override public int read(byte[] dest, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, dest.length);
            if (length == 0) return 0;
            if (!ready()) return -1;
            int n = Math.min(length, limit - pos);
            System.arraycopy(workspace.decoded, pos, dest, offset, n);
            pos += n;
            return n;
        }

        @Override public long skip(long length) throws IOException {
            if (length <= 0 || !ready()) return 0;
            int n = (int) Math.min(length, limit - pos);
            pos += n;
            return n;
        }

        @Override public void close() throws IOException {
            Workspace returned = workspace;
            if (returned == null) return;
            workspace = null;
            pos = limit = 0;
            try {
                source.close();
            } finally {
                IDLE.compareAndSet(null, returned);
            }
        }
    }

    /** Takes ownership of the supplied resource stream, even if header validation fails. */
    public static DataInputStream open(InputStream source) throws IOException {
        return open(source, false);
    }

    /** Sequential uploads use one idle 512 KiB lane buffer per decoding thread.
     * SHZ2 also leases one shared idle frame workspace of at most 12 MiB. */
    public static DataInputStream openForUpload(InputStream source) throws IOException {
        return open(source, true);
    }

    private static DataInputStream open(InputStream source, boolean reusable) throws IOException {
        if (source == null) throw new FileNotFoundException("Missing compressed model resource");
        InputStream owned = source;
        try {
            int size = reusable ? 4096 : 8192;
            owned = new GZIPInputStream(source, size);
            var data = new DataInputStream(new BufferedInputStream(owned, size));
            data.mark(4);
            int magic = data.readInt();
            if (magic == FRAMED) {
                owned = new Frames(data);
                data = new DataInputStream(owned);
                if (data.readInt() != MAGIC) throw new IOException("Invalid SHZ2 payload");
                return new DataInputStream(new PackedShm(data, true));
            }
            if (magic == ZSTD) {
                owned = Bundled.open(data);
                data = new DataInputStream(new BufferedInputStream(owned, 32768));
                magic = data.readInt();
                if (magic != MAGIC) throw new IOException("Invalid SHZ1 payload");
            }
            if (magic == MAGIC) return new DataInputStream(new PackedShm(data, reusable));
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
        byte[] row = buffers.row, lane = buffers.lane;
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
        return buffers.row[pos++] & 255;
    }

    @Override public int read(byte[] dest, int offset, int length) throws IOException {
        Objects.checkFromIndexSize(offset, length, dest.length);
        if (length == 0) return 0;
        if (pos == limit && next(0) < 0) return -1;
        int count = Math.min(length, limit - pos);
        System.arraycopy(buffers.row, pos, dest, offset, count);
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

    @Override public void close() throws IOException {
        var returned = buffers;
        if (returned == null) return;
        buffers = null;
        ended = true;
        pos = limit = 0;
        try {
            in.close();
        } finally {
            if (reusable) Buffers.IDLE.set(returned);
        }
    }
}

package com.gtl.enhancedcore.client.renderer;

import io.airlift.compress.zstd.ZstdDecompressor;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Lossless byte-delta runs for smooth bundled maps. Never used on a resource pack.
 * The sole decoder reuses bounded scratch instead of allocating full planes per texture.
 * The returned pixels are borrowed until the next read on this thread, in NativeImage order.
 */
public final class MaterialRuns {
    private static final int LIMIT = 262_144, HEADER = 13;
    private static final ThreadLocal<MaterialRuns> LOCAL = new ThreadLocal<>();
    private final byte[] packed = new byte[131_072], steps = new byte[LIMIT + 1];
    private final int[] pixels = new int[LIMIT];
    // RLE2 uses one native inflater per worker, without allocating per symbol during JVM warmup.
    private final Inflater inflater = new Inflater();
    private ZstdDecompressor legacy;

    private MaterialRuns() {}

    public record Frame(int width, int height, int[] rgba) {}

    public static Frame read(InputStream stream, String file) throws IOException {
        var decoder = LOCAL.get();
        if (decoder == null) {
            decoder = new MaterialRuns();
            LOCAL.set(decoder);
        }
        return decoder.decode(stream, file);
    }

    public static void releaseThread() {
        var decoder = LOCAL.get();
        LOCAL.remove();
        if (decoder != null) decoder.inflater.end();
    }

    private int inflate(int size) throws IOException {
        try {
            inflater.setInput(packed, HEADER, size - HEADER);
            int length = 0;
            while (!inflater.finished()) {
                int n = inflater.inflate(steps, length, steps.length - length);
                if (n == 0 && !inflater.finished()) throw new IOException("Incomplete RLE2 stream");
                length += n;
                if (length > LIMIT) throw new IOException("Oversized RLE2 stream");
            }
            if (length == 0 || inflater.getRemaining() != 0)
                throw new IOException("Empty or trailing RLE2 stream");
            return length;
        } catch (DataFormatException invalid) {
            throw new IOException("Invalid RLE2 stream", invalid);
        } finally {
            inflater.reset();
        }
    }

    // An incremental installation can still carry older, content-addressed RLE1 maps.
    private int legacy(int size) throws IOException {
        try {
            long expected = ZstdDecompressor.getDecompressedSize(packed, HEADER, size - HEADER);
            if (expected <= 0 || expected > LIMIT) throw new IOException("Invalid run stream size");
            if (legacy == null) legacy = new ZstdDecompressor();
            int length = legacy.decompress(packed, HEADER, size - HEADER, steps, 0, (int) expected);
            if (length != expected) throw new IOException("Incomplete material frame");
            return length;
        } catch (RuntimeException badFrame) {
            throw new IOException("Invalid material frame", badFrame);
        }
    }

    private Frame decode(InputStream stream, String file) throws IOException {
        int size = stream.readNBytes(packed, 0, packed.length);
        if (size <= HEADER || size == packed.length) throw new IOException("Invalid material size");
        // Only a frame pinned by our immutable classpath index can reach the decompressor.
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            hash.update(packed, 0, size);
            if (!file.equals(HexFormat.of().formatHex(hash.digest()) + ".rle"))
                throw new IOException("Corrupt material: " + file);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
        var header = ByteBuffer.wrap(packed);
        int type = header.getInt();
        if (type != 0x524c4531 && type != 0x524c4532) throw new IOException("Bad material header");
        int width = header.getShort(), height = header.getShort();
        int base = header.order(ByteOrder.LITTLE_ENDIAN).getInt();
        int mask = header.get() & 255;
        if (width < 1 || height < 1 || width > 1024 || height > 1024 || width * height > LIMIT
                || mask == 0 || mask > 15) throw new IOException("Invalid material dimensions or channels");

        int length = type == 0x524c4532 ? inflate(size) : legacy(size);

        int count = width * height;
        Arrays.fill(pixels, 0, count, base);
        int offset = 0;
        for (int ch = 0; ch < 4; ch++) {
            if ((mask & (1 << ch)) == 0) continue;
            int shift = 8 * ch;
            int initial = (base >>> shift) & 255, value = initial;
            int pos = -1;
            while (pos < count) {
                if (offset >= length) throw new IOException("Missing end of material plane");
                int token = steps[offset++] & 255;
                // Five bits for unchanged samples, three for small non-zero zigzag changes.
                // Escape 31 carries a full gap and delta. Zero changes extend long runs.
                int gap = token & 31, code = (token >>> 5) + 1;
                if (gap == 31) {
                    if (token != 31 || offset + 2 > length) throw new IOException("Truncated material run");
                    gap = steps[offset++] & 255;
                    code = steps[offset++] & 255;
                }
                int end = pos + gap + 1;
                if (end > count || end == count && code != 0) throw new IOException("Bad material run");
                int diff = (value ^ initial) << shift;
                if (diff != 0) for (int i = pos; i < end; i++) pixels[i] ^= diff;
                value = (value + ((code >>> 1) ^ -(code & 1))) & 255;
                pos = end;
            }
        }
        if (offset != length) throw new IOException("Trailing material bytes");
        return new Frame(width, height, pixels);
    }
}

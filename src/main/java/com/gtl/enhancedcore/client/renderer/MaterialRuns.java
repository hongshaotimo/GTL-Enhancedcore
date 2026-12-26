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

/**
 * Lossless byte-delta runs for smooth bundled maps. Never used on a resource pack.
 * The sole decoder reuses bounded scratch instead of allocating full planes per texture.
 * The returned pixels are borrowed until the next read on this thread, in NativeImage order.
 */
public final class MaterialRuns {
    private static final int LIMIT = 262_144, HEADER = 13;
    private static final ThreadLocal<MaterialRuns> LOCAL = ThreadLocal.withInitial(MaterialRuns::new);
    private final byte[] packed = new byte[131_072], steps = new byte[LIMIT];
    private final int[] pixels = new int[LIMIT];
    private final ZstdDecompressor zstd = new ZstdDecompressor();

    private MaterialRuns() {}

    public record Frame(int width, int height, int[] rgba) {}

    public static Frame read(InputStream stream, String file) throws IOException {
        return LOCAL.get().decode(stream, file);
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
        if (header.getInt() != 0x524c4531) throw new IOException("Bad RLE1 header");
        int width = header.getShort(), height = header.getShort();
        int base = header.order(ByteOrder.LITTLE_ENDIAN).getInt();
        int mask = header.get() & 255;
        if (width < 1 || height < 1 || width > 1024 || height > 1024 || width * height > LIMIT
                || mask == 0 || mask > 15) throw new IOException("Invalid RLE1 dimensions or channels");

        int length;
        try {
            long expected = ZstdDecompressor.getDecompressedSize(packed, HEADER, size - HEADER);
            if (expected <= 0 || expected > steps.length) throw new IOException("Invalid run stream size");
            length = zstd.decompress(packed, HEADER, size - HEADER, steps, 0, (int) expected);
            if (length != expected) throw new IOException("Incomplete material frame");
        } catch (RuntimeException badFrame) {
            throw new IOException("Invalid material frame", badFrame);
        }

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

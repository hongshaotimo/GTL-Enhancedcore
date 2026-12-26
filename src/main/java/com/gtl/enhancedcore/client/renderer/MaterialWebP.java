/*
 * Static VP8L subset for the machine material loader, adapted from the
 * WebP lossless specification and org.glavo:webp 0.2.0 (Copyright 2026 Glavo).
 * Modified for streaming, worker-local bounded scratch and in-place decoding.
 * Licensed under Apache-2.0. See META-INF/asset-codecs/LICENSE-2.0.txt.
 */
package com.gtl.enhancedcore.client.renderer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.util.Arrays;

import static com.gtl.enhancedcore.client.renderer.MaterialPredictor.blocks;

/**
 * A single, static VP8L chunk. The caller checks the RIFF header and owns the upload buffer.
 * Never stages another full image or the compressed file. Control planes are subsampled
 * by at least four in each dimension, with no recursive entropy or transform images.
 */
final class MaterialWebP {
    private static final ThreadLocal<MaterialWebP> WORKER = ThreadLocal.withInitial(MaterialWebP::new);
    // VP8L distance codes 1..120, packed as (rows back << 4) | (columns back + 7).
    private static final int[] NEARBY = {
            0x17, 0x08, 0x18, 0x16, 0x27, 0x09, 0x28, 0x26, 0x19, 0x15, 0x29, 0x25,
            0x37, 0x0a, 0x38, 0x36, 0x1a, 0x14, 0x39, 0x35, 0x2a, 0x24, 0x47, 0x0b,
            0x48, 0x46, 0x1b, 0x13, 0x3a, 0x34, 0x49, 0x45, 0x2b, 0x23, 0x57, 0x4a,
            0x44, 0x3b, 0x33, 0x0c, 0x58, 0x56, 0x1c, 0x12, 0x59, 0x55, 0x2c, 0x22,
            0x4b, 0x43, 0x5a, 0x54, 0x3c, 0x32, 0x67, 0x0d, 0x68, 0x66, 0x1d, 0x11,
            0x69, 0x65, 0x2d, 0x21, 0x5b, 0x53, 0x4c, 0x42, 0x6a, 0x64, 0x3d, 0x31,
            0x77, 0x0e, 0x78, 0x76, 0x5c, 0x52, 0x1e, 0x10, 0x6b, 0x63, 0x4d, 0x41,
            0x79, 0x75, 0x2e, 0x20, 0x7a, 0x74, 0x3e, 0x30, 0x6c, 0x62, 0x5d, 0x51,
            0x0f, 0x7b, 0x73, 0x4e, 0x40, 0x1f, 0x2f, 0x6d, 0x61, 0x3f, 0x7c, 0x72,
            0x5e, 0x50, 0x4f, 0x7d, 0x71, 0x6e, 0x60, 0x5f, 0x7e, 0x70, 0x6f, 0x7f
    };
    private final MaterialPrefix bits = new MaterialPrefix();
    private final int[] order = new int[4], shifts = new int[4];
    private final int[] palette = new int[256], cache = new int[2048];
    private final int[] roots = new int[1024 * 5];
    private final int[][] planes = {new int[0], new int[0], new int[0]};

    private MaterialWebP() {}

    static void decode(InputStream input, int payload, int width, int height, IntBuffer pixels) throws IOException {
        if (payload < 1 || payload > 48 << 20 || width < 1 || height < 1 || width > 4096 || height > 4096
                || pixels.limit() != width * height) throw new IOException("Invalid VP8L dimensions or payload");
        MaterialWebP worker = WORKER.get();
        worker.bits.begin(input, payload);
        try {
            worker.read(width, height, pixels);
            worker.bits.end();
        } finally {
            worker.bits.release();
            for (int i = 0; i < worker.planes.length; i++)
                if (worker.planes[i].length > 65536) worker.planes[i] = new int[0];
        }
    }

    private int[] plane(int slot, int w, int h) throws IOException {
        int n = w * h;
        if (planes[slot].length < n) planes[slot] = new int[Integer.highestOneBit(2 * n - 1)];
        image(w, h, false, IntBuffer.wrap(planes[slot], 0, n));
        return planes[slot];
    }

    private void read(int width, int height, IntBuffer pixels) throws IOException {
        int seen = 0, count = 0, stride = width;
        while (bits.read(1) != 0) {
            int type = bits.read(2);
            if ((seen & (1 << type)) != 0) throw new IOException("Duplicate VP8L transform");
            seen |= 1 << type;
            order[count++] = type;
            if (type < 2) {
                int shift = shifts[type] = 2 + bits.read(3);
                plane(type, blocks(stride, shift), blocks(height, shift));
            } else if (type == 3) {
                int n = bits.read(8) + 1;
                image(n, 1, false, IntBuffer.wrap(palette, 0, n));
                for (int i = 1; i < n; i++) palette[i] = MaterialPredictor.add(palette[i], palette[i - 1]);
                Arrays.fill(palette, n, 256, 0);
                shifts[3] = n <= 2 ? 3 : n <= 4 ? 2 : n <= 16 ? 1 : 0;
                stride = blocks(stride, shifts[3]);
            }
        }
        image(stride, height, true, pixels);
        while (count > 0) {
            switch (order[--count]) {
                case 0 -> MaterialPredictor.predict(pixels, stride, height, shifts[0], planes[0]);
                case 1 -> MaterialPredictor.colors(pixels, stride, height, shifts[1], planes[1]);
                case 2 -> MaterialPredictor.green(pixels, stride * height);
                case 3 -> {
                    stride = width;
                    MaterialPredictor.palette(pixels, stride, height, shifts[3], palette);
                }
            }
        }
    }

    private void image(int w, int h, boolean main, IntBuffer target) throws IOException {
        int cacheBits = 0, cacheSize = 0;
        if (bits.read(1) != 0) {
            cacheBits = bits.read(4);
            if (cacheBits == 0 || cacheBits > 11) throw new IOException("Invalid VP8L color cache");
            cacheSize = 1 << cacheBits;
        }
        int shift = 0, cols = 0, groups = 1;
        if (main && bits.read(1) != 0) {
            shift = bits.read(3) + 2;
            cols = blocks(w, shift);
            int rows = blocks(h, shift);
            int[] meta = plane(2, cols, rows);
            for (int i = 0; i < cols * rows; i++) {
                int group = (meta[i] >>> 8) & 65535;
                groups = Math.max(groups, group + 1);
                meta[i] = 5 * group;
            }
            if (groups > roots.length / 5) throw new IOException("Too many VP8L code groups");
        }
        Arrays.fill(cache, 0, cacheSize, 0);
        bits.resetTables();
        for (int i = 0; i < groups * 5; i += 5) {
            roots[i] = bits.tree(280 + cacheSize);
            roots[i + 1] = bits.tree(256);
            roots[i + 2] = bits.tree(256);
            roots[i + 3] = bits.tree(256);
            roots[i + 4] = bits.tree(40);
        }
        expand(w, w * h, target, shift, cols, cacheBits);
    }

    private void expand(int width, int count, IntBuffer data, int shift, int cols, int cacheBits) throws IOException {
        int end = shift == 0 ? count : 0, group = 0;
        int hashShift = 32 - cacheBits;
        for (int i = 0; i < count;) {
            if (i >= end) {
                int y = i / width;
                int x = i - y * width;
                group = planes[2][(y >>> shift) * cols + (x >>> shift)];
                end = y * width + Math.min(width, ((x >>> shift) + 1) << shift);
            }
            int green = bits.symbol(roots[group]);
            if (green < 256) {
                int argb = (green << 8) | (bits.symbol(roots[group + 1]) << 16)
                        | bits.symbol(roots[group + 2]) | (bits.symbol(roots[group + 3]) << 24);
                data.put(i++, argb);
                if (cacheBits != 0) cache[(argb * 0x1e35a7bd) >>> hashShift] = argb;
            } else if (green >= 280) {
                data.put(i++, cache[green - 280]);
                if (i < end) {
                    int next = bits.nextColor(roots[group]);
                    if (next >= 0) data.put(i++, cache[next]);
                }
            } else {
                int length = lz(green - 256);
                int distance = lz(bits.symbol(roots[group + 4]));
                if (distance <= 120) {
                    int delta = NEARBY[distance - 1];
                    distance = Math.max(1, (delta >>> 4) * width + (delta & 15) - 7);
                } else distance -= 120;
                if (distance > i || length > count - i) throw new IOException("Bad VP8L backward copy");
                int stop = i + length;
                if (distance == 1) {
                    int value = data.get(i - 1);
                    while (i < stop) data.put(i++, value);
                } else {
                    // Copies can overlap. The next symbol sees every preceding decoded pixel.
                    while (i < stop) {
                        int value = data.get(i - distance);
                        data.put(i++, value);
                        if (cacheBits != 0) cache[(value * 0x1e35a7bd) >>> hashShift] = value;
                    }
                }
            }
        }
    }

    private int lz(int code) throws IOException {
        if (code < 4) return code + 1;
        int n = (code >>> 1) - 1;
        return ((2 | (code & 1)) << n) + bits.read(n) + 1;
    }
}

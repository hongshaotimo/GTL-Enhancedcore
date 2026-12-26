/*
 * Static VP8L subset for the machine material loader, adapted from the
 * WebP lossless specification and org.glavo:webp 0.2.0 (Copyright 2026 Glavo).
 * Modified for streaming, worker-local bounded scratch and in-place decoding.
 * Licensed under Apache-2.0. See META-INF/asset-codecs/LICENSE-2.0.txt.
 */
package com.gtl.enhancedcore.client.renderer;

import java.io.IOException;
import java.nio.IntBuffer;

/** Inverse VP8L transforms, in the final upload buffer (native ARGB words). */
final class MaterialPredictor {
    private MaterialPredictor() {}

    static int blocks(int n, int shift) {
        return (n + (1 << shift) - 1) >>> shift;
    }

    static int add(int a, int b) {
        int rb = 0x00ff00ff;
        return (((a & rb) + (b & rb)) & rb) | (((a & ~rb) + (b & ~rb)) & ~rb);
    }

    private static int average(int a, int b) {
        return (a & b) + (((a ^ b) & 0xfefefefe) >>> 1);
    }

    private static int distance(int a, int b) {
        return Math.abs((a & 255) - (b & 255)) + Math.abs(((a >>> 8) & 255) - ((b >>> 8) & 255))
                + Math.abs(((a >>> 16) & 255) - ((b >>> 16) & 255)) + Math.abs((a >>> 24) - (b >>> 24));
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    private static int gradient(int a, int b, int c) {
        return clamp((a & 255) + (b & 255) - (c & 255));
    }

    private static int half(int a, int c) {
        int v = a & 255;
        return clamp(v + (v - (c & 255)) / 2);
    }

    private static int extrapolate(int left, int top, int corner, boolean partial) {
        if (partial) {
            int p = average(left, top);
            return half(p, corner) | (half(p >>> 8, corner >>> 8) << 8)
                    | (half(p >>> 16, corner >>> 16) << 16) | (half(p >>> 24, corner >>> 24) << 24);
        }
        return gradient(left, top, corner) | (gradient(left >>> 8, top >>> 8, corner >>> 8) << 8)
                | (gradient(left >>> 16, top >>> 16, corner >>> 16) << 16)
                | (gradient(left >>> 24, top >>> 24, corner >>> 24) << 24);
    }

    static void predict(IntBuffer pixels, int width, int height, int shift, int[] tiles) throws IOException {
        int left = 0xff000000;
        for (int i = 0; i < width; i++) {
            left = add(left, pixels.get(i));
            pixels.put(i, left);
        }
        int cols = blocks(width, shift);
        for (int y = 1; y < height; y++) {
            int start = y * width;
            left = add(pixels.get(start), pixels.get(start - width));
            pixels.put(start, left);
            int tile = (y >>> shift) * cols;
            for (int x = 1; x < width;) {
                int mode = (tiles[tile + (x >>> shift)] >>> 8) & 255;
                if (mode >= 14) throw new IOException("Unknown VP8L predictor");
                int end = start + Math.min(width, ((x >>> shift) + 1) << shift);
                for (int i = start + x; i < end; i++) {
                    int above = i - width;
                    int top = pixels.get(above), corner = pixels.get(above - 1);
                    // At the right edge, top-right wraps to the first pixel of this row.
                    int guess = switch (mode) {
                        case 0 -> 0xff000000;
                        case 1 -> left;
                        case 2 -> top;
                        case 3 -> pixels.get(above + 1);
                        case 4 -> corner;
                        case 5 -> average(average(left, pixels.get(above + 1)), top);
                        case 6 -> average(left, corner);
                        case 7 -> average(left, top);
                        case 8 -> average(corner, top);
                        case 9 -> average(top, pixels.get(above + 1));
                        case 10 -> average(average(left, corner), average(top, pixels.get(above + 1)));
                        case 11 -> distance(top, corner) < distance(left, corner) ? left : top;
                        default -> extrapolate(left, top, corner, mode == 13);
                    };
                    left = add(pixels.get(i), guess);
                    pixels.put(i, left);
                }
                x = end - start;
            }
        }
    }

    static void colors(IntBuffer pixels, int width, int height, int shift, int[] coefficients) {
        int cols = blocks(width, shift);
        for (int y = 0; y < height; y++) {
            int tile = (y >>> shift) * cols;
            for (int c = 0; c < cols; c++) {
                int k = coefficients[tile + c];
                if ((k & 0xffffff) == 0) continue;
                int gr = (byte) k, gb = (byte) (k >>> 8), rb = (byte) (k >>> 16);
                int end = y * width + Math.min(width, (c + 1) << shift);
                for (int i = y * width + (c << shift); i < end; i++) {
                    int p = pixels.get(i);
                    int g = (byte) (p >>> 8);
                    int r = ((p >>> 16) + ((gr * g) >> 5)) & 255;
                    int b = (p + ((gb * g) >> 5) + ((rb * (byte) r) >> 5)) & 255;
                    pixels.put(i, (p & 0xff00ff00) | (r << 16) | b);
                }
            }
        }
    }

    static void green(IntBuffer pixels, int count) {
        for (int i = 0; i < count; i++) {
            int p = pixels.get(i);
            int g = (p >>> 8) & 255;
            pixels.put(i, add(p, (g << 16) | g));
        }
    }

    static void palette(IntBuffer pixels, int width, int height, int shift, int[] colors) {
        int stride = blocks(width, shift), n = 8 >>> shift, mask = (1 << n) - 1;
        // Expanding backwards keeps unread indices intact, including partial last bytes.
        for (int y = height - 1; y >= 0; y--) {
            for (int x = width - 1; x >= 0; x--) {
                int packed = pixels.get(y * stride + (x >>> shift)) >>> 8;
                int index = (packed >>> ((x & ((1 << shift) - 1)) * n)) & mask;
                pixels.put(y * width + x, colors[index]);
            }
        }
    }
}

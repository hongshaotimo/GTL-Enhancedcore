package com.gtl.enhancedcore;

import com.gtl.enhancedcore.client.performance.map.MapRasterSnapshot;
import com.gtl.enhancedcore.client.performance.map.MapRasterTransform;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.Executors;

final class MapRasterTransformRegression {
    private static int assertions;

    static int run() {
        assertions = 0;
        for (int length : new int[]{1, 17, 512 * 512}) compare(length);
        snapshot();
        return assertions;
    }

    private static void snapshot() {
        int size = 512 * 512;
        var h = new short[size];
        var light = new short[size];
        var f = new int[size];
        var g = new int[size];
        var w = new int[size];
        int[][] same = planes(size);
        int[][] wanted = planes(size);
        var random = new Random(0x53415645);
        try (var workers = Executors.newFixedThreadPool(3)) {
            for (int cycle = 0; cycle < 4; cycle++) {
                for (int i = 0; i < size; i++) {
                    // Mix repeated rows and changes to a single channel at strip boundaries.
                    if (cycle == 0 || i < 512) {
                        h[i] = (short) random.nextInt();
                        light[i] = (short) random.nextInt();
                        f[i] = random.nextInt();
                        g[i] = random.nextInt();
                        w[i] = random.nextInt();
                    } else {
                        h[i] = h[i - 512];
                        light[i] = light[i - 512];
                        f[i] = f[i - 512];
                        g[i] = g[i - 512];
                        w[i] = w[i - 512];
                        if (cycle == 3 && i == size - 1) w[i] ^= 0x80;
                        if (cycle == 2 && (i % 128 == 0 || i % 128 == 127)) {
                            switch (i / 128 % 5) {
                                case 0 -> h[i]++;
                                case 1 -> light[i]++;
                                case 2 -> f[i] ^= 1 << 24;
                                case 3 -> g[i] ^= 1 << 29;
                                case 4 -> w[i] ^= 1 << 31;
                            }
                        }
                    }
                    wanted[0][i] = h[i] * 65536 + Short.toUnsignedInt(light[i]);
                    wanted[1][i] = f[i] & 0xffffff;
                    wanted[2][i] = g[i] & 0xffffff;
                    wanted[3][i] = w[i] & 0xffffff;
                    wanted[4][i] = (f[i] >>> 24) * 65536 + (g[i] >>> 24) * 256 + (w[i] >>> 24);
                }
                var first = MapRasterSnapshot.capture(h, light, f, g, w);
                var second = MapRasterSnapshot.capture(h, light, f, g, w);
                Arrays.fill(h, (short) 0);
                Arrays.fill(light, (short) 0);
                Arrays.fill(f, 0);
                Arrays.fill(g, 0);
                Arrays.fill(w, 0);
                var empty = MapRasterSnapshot.capture(h, light, f, g, w);
                second.populate(same, 3, workers);
                check(Arrays.deepEquals(wanted, same), "Parallel copy survives later mutations");
                empty.populate(same, 1, null);
                check(Arrays.deepEquals(same, planes(size)), "No previous region pixels escaped");
                first.populate(same, 1, null);
                check(Arrays.deepEquals(wanted, same), "Queued saves own their entire snapshot");
                try {
                    first.populate(same, 1, null);
                    throw new AssertionError("Replayed a consumed snapshot");
                } catch (IllegalStateException expected) {
                    assertions++;
                }
            }
        }
    }

    private static void compare(int length) {
        short[] height = new short[length], waterLight = new short[length];
        int[] foliage = new int[length], grass = new int[length], water = new int[length];
        Random random = new Random(0x4d415052415354L + length);
        for (int i = 0; i < length; i++) {
            height[i] = (short) random.nextInt(); waterLight[i] = (short) random.nextInt();
            foliage[i] = random.nextInt(); grass[i] = random.nextInt(); water[i] = random.nextInt();
        }
        int[][] serial = planes(length), parallel = planes(length);
        MapRasterTransform.populate(height, waterLight, foliage, grass, water, serial, 1, null);
        var executor = Executors.newFixedThreadPool(4);
        try { MapRasterTransform.populate(height, waterLight, foliage, grass, water, parallel, 4, executor); }
        finally { executor.shutdownNow(); }
        for (int i = 0; i < serial.length; i++) {
            check(Arrays.equals(serial[i], parallel[i]), "Serial and worker pixels match for plane " + i + " length " + length);
        }
    }

    private static int[][] planes(int length) {
        return new int[][]{new int[length], new int[length], new int[length], new int[length], new int[length]};
    }

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}

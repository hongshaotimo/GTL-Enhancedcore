package com.gtl.enhancedcore.client.performance.map;

import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.function.IntConsumer;

/** Pure pixel conversion. Each worker owns one destination plane. */
public final class MapRasterTransform {
    private MapRasterTransform() {}

    public static void populate(short[] height, short[] waterLightAndBiome, int[] foliage, int[] grass, int[] water,
                                int[][] output, int workers, ExecutorService executor) {
        int pixels = height.length;
        if (pixels != waterLightAndBiome.length || pixels != foliage.length || pixels != grass.length
                || pixels != water.length) throw new IllegalArgumentException("Invalid map planes");
        render(pixels, output, workers, executor, plane -> fillPlane(height, waterLightAndBiome,
                foliage, grass, water, output[plane], plane, 0, 0, pixels));
    }

    static void render(int pixels, int[][] output, int workers, ExecutorService executor, IntConsumer convert) {
        if (output.length != 5) throw new IllegalArgumentException("Expected five map planes");
        for (int[] plane : output) if (plane.length != pixels) throw new IllegalArgumentException("Invalid output plane");
        if (workers > 1 && executor != null) {
            var tasks = new ArrayList<Callable<Void>>(5);
            for (int p = 0; p < 5; p++) {
                int plane = p;
                tasks.add(() -> {
                    convert.accept(plane);
                    return null;
                });
            }
            try {
                for (var future : executor.invokeAll(tasks)) future.get();
                return;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while building FTB map image", interrupted);
            } catch (ExecutionException failed) {
                // invokeAll completed the whole batch. Retry all planes serially.
            }
        }
        for (int p = 0; p < 5; p++) convert.accept(p);
    }

    static void fillPlane(short[] height, short[] light, int[] foliage, int[] grass, int[] water, int[] target,
                          int plane, int start, int offset, int length) {
        int end = start + length;
        switch (plane) {
            case 0 -> {
                for (int i = start; i < end; i++) target[offset++] = (height[i] << 16) | (light[i] & 0xffff);
            }
            case 1, 2, 3 -> {
                int[] source = plane == 1 ? foliage : plane == 2 ? grass : water;
                for (int i = start; i < end; i++) target[offset++] = source[i] & 0x00ffffff;
            }
            case 4 -> {
                for (int i = start; i < end; i++) {
                    target[offset++] = ((foliage[i] >>> 24) << 16) | ((grass[i] >>> 24) << 8) | (water[i] >>> 24);
                }
            }
            default -> throw new IllegalArgumentException("Unknown image plane: " + plane);
        }
    }
}

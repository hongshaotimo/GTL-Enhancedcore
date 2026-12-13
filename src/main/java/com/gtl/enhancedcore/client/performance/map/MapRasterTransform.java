package com.gtl.enhancedcore.client.performance.map;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

/** Pure pixel conversion; parallel workers only read private snapshots and write distinct planes. */
public final class MapRasterTransform {
    private MapRasterTransform() {}

    public static void populate(short[] height, short[] waterLightAndBiome, int[] foliage, int[] grass, int[] water,
                                int[][] output, int workers, ExecutorService executor) {
        int pixels = height.length;
        if (pixels != waterLightAndBiome.length || pixels != foliage.length || pixels != grass.length
                || pixels != water.length || output.length != 5) throw new IllegalArgumentException("Invalid map planes");
        for (int[] plane : output) if (plane.length != pixels) throw new IllegalArgumentException("Invalid output plane");
        if (workers <= 1 || executor == null) {
            fill(height, waterLightAndBiome, foliage, grass, water, output);
            return;
        }

        // The save task owns snapshots; workers can read them directly.
        List<java.util.concurrent.Callable<Void>> tasks = new ArrayList<>(5);
        for (int plane = 0; plane < 5; plane++) {
            final int index = plane;
            tasks.add(() -> {
                fillPlane(height, waterLightAndBiome, foliage, grass, water, output[index], index);
                return null;
            });
        }
        try {
            for (var future : executor.invokeAll(tasks)) future.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while building FTB map image", interrupted);
        } catch (ExecutionException failed) {
            fill(height, waterLightAndBiome, foliage, grass, water, output);
        }
    }

    private static void fill(short[] height, short[] waterLightAndBiome, int[] foliage, int[] grass, int[] water,
                             int[][] output) {
        int[] data = output[0], leaves = output[1], grasses = output[2], waters = output[3], blocks = output[4];
        for (int i = 0; i < height.length; i++) {
            int f = foliage[i], g = grass[i], w = water[i];
            data[i] = (height[i] & 0xffff) << 16 | (waterLightAndBiome[i] & 0xffff);
            leaves[i] = f & 0x00ffffff;
            grasses[i] = g & 0x00ffffff;
            waters[i] = w & 0x00ffffff;
            blocks[i] = ((f >>> 24) << 16) | ((g >>> 24) << 8) | (w >>> 24);
        }
    }

    private static void fillPlane(short[] height, short[] waterLightAndBiome, int[] foliage, int[] grass, int[] water,
                                  int[] target, int plane) {
        for (int i = 0; i < target.length; i++) {
            target[i] = switch (plane) {
                case 0 -> (height[i] & 0xffff) << 16 | (waterLightAndBiome[i] & 0xffff);
                case 1 -> foliage[i] & 0x00ffffff;
                case 2 -> grass[i] & 0x00ffffff;
                case 3 -> water[i] & 0x00ffffff;
                case 4 -> ((foliage[i] >>> 24 & 0xff) << 16)
                        | ((grass[i] >>> 24 & 0xff) << 8) | (water[i] >>> 24 & 0xff);
                default -> throw new IllegalArgumentException("Unknown image plane: " + plane);
            };
        }
    }
}

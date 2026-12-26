package com.gtl.enhancedcore.client.afterlight.stage;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import java.util.zip.GZIPInputStream;

/**
 * Build only the exterior faces observable along this shot. Read the shipped
 * pattern on a worker. The mask selects preview ports and suppresses the native
 * blocks replaced by Impulse's moving geometry, exactly as at capture time.
 * Each face needs two 32-bit words, including its four ambient occlusion samples.
 */
final class StageShell {
    static final int ROW_WIDTH = 1024;
    final int[] words;
    final int faces;

    StageShell(StageReel reel, StageReel.Shot shot) throws IOException {
        int width, height, depth, stride, slab;
        byte[] volume;
        try (var file = StageReel.resource(shot.pattern);
             var stream = new GZIPInputStream(file, 65536)) {
            width = dimension(stream, ' ');
            height = dimension(stream, ' ');
            depth = dimension(stream, '\n');
            if ((long) width * height * depth > 24_000_000) throw new IOException("Oversize stage volume");
            stride = width + 2;
            slab = stride * (height + 2);
            volume = new byte[slab * (depth + 2)];
            byte[] row = new byte[width + 1];
            int total = 0, next = 0, cell = 0;
            int[] overrides = shot.exceptions;
            for (int z = 0; z < depth; z++) {
                check();
                int block = (shot.direct ? z + 1 : depth - z) * slab;
                for (int y = 0; y < height; y++) {
                    if (stream.readNBytes(row, 0, row.length) < width) throw new IOException("Short stage row");
                    int at = block + (y + 1) * stride + (shot.direct ? 1 : width);
                    for (int x = 0; x < width; x++, cell++, at += shot.direct ? 1 : -1) {
                        byte v = shot.palette[row[x] & 255];
                        if (next < overrides.length && overrides[next] >>> 7 == cell)
                            v = (byte) (overrides[next++] & 127);
                        if (v == 0) continue;
                        volume[at] = v;
                        total++;
                    }
                }
            }
            if (next != overrides.length || stream.read() != -1 || total != shot.cells)
                throw new IOException("Stage shell mismatch " + shot.index + " (" + total + "/" + shot.cells + ")");
        }

        int[] deltas = {-1, 1, -stride, stride, -slab, slab};
        int[] output = new int[shot.cells * 4 + ROW_WIDTH * 2];
        int n = 0;
        for (int z = 0; z < depth; z++) {
            check();
            for (int y = 0; y < height; y++) {
                int at = (z + 1) * slab + (y + 1) * stride + 1;
                for (int x = 0; x < width; x++, at++) {
                    int m = volume[at] * 7;
                    if (m == 0) continue;
                    int xyz = x | y << 9 | z << 18;
                    for (int d = 0; d < 6; d++) {
                        int front = at + deltas[d];
                        if (volume[front] != 0 || hidden(shot, x, y, z, d)) continue;
                        int a = d < 2 ? stride : d < 4 ? slab : 1;
                        int b = d < 2 ? slab : d < 4 ? 1 : stride;
                        int occlusion = shade(volume, front, -a, -b)
                                | shade(volume, front, a, -b) << 2
                                | shade(volume, front, a, b) << 4
                                | shade(volume, front, -a, b) << 6;
                        if (n == output.length) output = Arrays.copyOf(output, n + (n >> 1 & ~1));
                        output[n++] = xyz | d << 27;
                        output[n++] = (reel.materials[m + d] & 255)
                                | (reel.materials[m + 6] & 255) << 8 | occlusion << 16;
                    }
                }
            }
        }
        faces = n / 2;
        int needed = rows() * ROW_WIDTH * 2;
        words = needed > output.length ? Arrays.copyOf(output, needed) : output;
    }

    int rows() {
        return (faces + ROW_WIDTH - 1) / ROW_WIDTH;
    }

    private static int dimension(GZIPInputStream in, int terminator) throws IOException {
        int number = 0;
        for (int i = 0; i < 4; i++) {
            int c = in.read();
            if (c == terminator && number > 0 && number <= 512) return number;
            if (c < '0' || c > '9') break;
            number = number * 10 + c - '0';
        }
        throw new IOException("Invalid stage dimensions");
    }

    private static int shade(byte[] data, int at, int x, int y) {
        int sides = (data[at + x] == 0 ? 0 : 1) + (data[at + y] == 0 ? 0 : 1);
        return sides == 2 ? 3 : sides + (data[at + x + y] == 0 ? 0 : 1);
    }

    private static boolean hidden(StageReel.Shot shot, int x, int y, int z, int face) {
        return switch (face) {
            case 0 -> shot.min.x >= x - shot.x - .5f;
            case 1 -> shot.max.x <= x - shot.x + .5f;
            case 2 -> shot.min.y >= y - shot.y - .5f;
            case 3 -> shot.max.y <= y - shot.y + .5f;
            case 4 -> shot.min.z >= z - shot.z - .5f;
            default -> shot.max.z <= z - shot.z + .5f;
        };
    }

    private static void check() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }
}

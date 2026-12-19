package com.gtl.enhancedcore.common.structure;

/** An exact horizontal overlap test against Forge's watched chunks. Each key represents
 * 8x8 chunks, one bit per chunk; negative chunk coordinates follow floor division. */
final class ShellWatchGrid {
    private ShellWatchGrid() {}

    static long key(int chunkX, int chunkZ) {
        return cell(chunkX >> 3, chunkZ >> 3);
    }

    static long cell(int cellX, int cellZ) {
        return ((long)cellX << 32) | (cellZ & 0xffffffffL);
    }

    static long bit(int chunkX, int chunkZ) {
        return 1L << ((chunkX & 7) + 8 * (chunkZ & 7));
    }

    /** AABBs are half-open; nextDown does not work here for -0.0 divided by 16. */
    static int first(double min) { return (int)Math.floor(min / 16); }
    static int last(double max) { return (int)Math.ceil(max / 16) - 1; }

    record Footprint(int minX, int minZ, int maxX, int maxZ) {
        static Footprint of(double x0, double z0, double x1, double z1) {
            return new Footprint(first(x0), first(z0), last(x1), last(z1));
        }

        long mask(long key) {
            int x = (int)(key >> 32) << 3;
            int z = (int)key << 3;
            int a = Math.max(0, minX - x), b = Math.min(7, maxX - x);
            int c = Math.max(0, minZ - z), d = Math.min(7, maxZ - z);
            if (a > b || c > d) return 0;
            long row = ((2L << b) - (1L << a)) * 0x0101010101010101L;
            return row & (-1L << (8 * c)) & (-1L >>> (8 * (7 - d)));
        }
    }
}

package com.gtl.enhancedcore.client.renderer;

import java.util.Arrays;

/**
 * Sort signed (depth, triangle id) keys exactly. When the emitter visits ids in
 * increasing unsigned order, a stable sort of the high half already has the
 * same tie breaker as Arrays.sort(long[]).
 */
final class FilmOrder {
    private static final int MAX_KEYS = 65_536;
    private static final ThreadLocal<FilmOrder> CURRENT = ThreadLocal.withInitial(FilmOrder::new);
    private final int[] bins = new int[4 * 256];
    private long[] scratch = new long[0];

    private FilmOrder() {}

    static void sort(long[] keys, int size) {
        if (size < 512 || size > MAX_KEYS) {
            Arrays.sort(keys, 0, size);
            return;
        }
        CURRENT.get().sortDepths(keys, size);
    }

    private void sortDepths(long[] keys, int size) {
        Arrays.fill(bins, 0);
        int varying = 0;
        int first = (int) (keys[0] >> 32);
        int previous = 0;
        for (int i = 0; i < size; i++) {
            long key = keys[i];
            int id = (int) key;
            if (Integer.compareUnsigned(id, previous) < 0) {
                Arrays.sort(keys, 0, size);
                return;
            }
            previous = id;
            int depth = (int) (key >> 32);
            varying |= depth ^ first;
            bins[depth & 255]++;
            bins[256 + ((depth >>> 8) & 255)]++;
            bins[512 + ((depth >>> 16) & 255)]++;
            bins[768 + ((depth >>> 24) ^ 128)]++;
        }
        if (varying == 0) return;
        if (scratch.length < size) scratch = new long[Integer.highestOneBit(2 * size - 1)];
        long[] from = keys, to = scratch;
        for (int shift = 0; shift < 32; shift += 8) {
            if (((varying >>> shift) & 255) == 0) continue;
            int base = (shift / 8) * 256;
            // Flip the sign bit in the last pass so negative depths come first.
            int sign = shift == 24 ? 128 : 0;
            int sum = 0;
            for (int k = base; k < base + 256; k++) {
                int count = bins[k];
                bins[k] = sum;
                sum += count;
            }
            for (int i = 0; i < size; i++) {
                long key = from[i];
                int digit = ((int) (key >>> (32 + shift)) & 255) ^ sign;
                to[bins[base + digit]++] = key;
            }
            long[] tmp = from;
            from = to;
            to = tmp;
        }
        if (from != keys) System.arraycopy(from, 0, keys, 0, size);
    }
}

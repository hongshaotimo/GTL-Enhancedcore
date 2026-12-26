package com.gtl.enhancedcore.client.performance.map;

import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;

/**
 * An immutable copy of one FTB Chunks save, consumed once by the map executor.
 * A strip can point to the preceding row only when all five channels match
 * the private copy. No worker reads live map arrays or a neighboring save.
 */
public final class MapRasterSnapshot {
    private static final int WIDTH = 512;
    private static final int PIXELS = WIDTH * WIDTH;
    private static final int STRIP = 128;
    private static final int PER_ROW = WIDTH / STRIP;
    private static final int PAGE = 4096;
    private static final int PER_PAGE = PAGE / STRIP;
    // 64 KiB per page. Bound idle memory to one dense region across all saves.
    private static final ArrayBlockingQueue<Page> FREE = new ArrayBlockingQueue<>(PIXELS / PAGE);

    private final short[] slots = new short[PIXELS / STRIP];
    private final Page[] pages = new Page[PIXELS / PAGE];
    private int used;
    private boolean consumed;

    private MapRasterSnapshot() {}

    public static MapRasterSnapshot capture(short[] height, short[] light, int[] foliage, int[] grass, int[] water) {
        if (height.length != PIXELS || light.length != PIXELS || foliage.length != PIXELS
                || grass.length != PIXELS || water.length != PIXELS) {
            throw new IllegalArgumentException("Expected five 512 by 512 FTB map planes");
        }
        var copy = new MapRasterSnapshot();
        int size = 0;
        for (int i = 0; i < copy.slots.length; i++) {
            int start = i * STRIP;
            if (i >= PER_ROW) {
                int above = copy.slots[i - PER_ROW];
                Page prev = copy.pages[above / PER_PAGE];
                if (prev.matches(above % PER_PAGE * STRIP, height, light, foliage, grass, water, start)) {
                    copy.slots[i] = (short) above;
                    continue;
                }
            }
            if (size % PER_PAGE == 0) {
                Page page = FREE.poll();
                copy.pages[copy.used++] = page == null ? new Page() : page;
            }
            copy.pages[size / PER_PAGE].copy(size % PER_PAGE * STRIP, height, light, foliage, grass, water, start);
            copy.slots[i] = (short) size++;
        }
        return copy;
    }

    public synchronized void populate(int[][] output, int workers, ExecutorService executor) {
        if (consumed) throw new IllegalStateException("FTB map snapshot already consumed");
        consumed = true;
        // Recycle only after a completed conversion. An interrupted invokeAll
        // can return before a cancelled task has stopped reading its page.
        MapRasterTransform.render(PIXELS, output, workers, executor, plane -> write(plane, output[plane]));
        for (int i = 0; i < used; i++) {
            FREE.offer(pages[i]);
            pages[i] = null;
        }
    }

    private void write(int plane, int[] target) {
        for (int i = 0; i < slots.length; i++) {
            int slot = slots[i];
            int pos = i * STRIP;
            if (i >= PER_ROW && slot == slots[i - PER_ROW]) {
                System.arraycopy(target, pos - WIDTH, target, pos, STRIP);
            } else {
                Page p = pages[slot / PER_PAGE];
                MapRasterTransform.fillPlane(p.height, p.light, p.foliage, p.grass, p.water,
                        target, plane, slot % PER_PAGE * STRIP, pos, STRIP);
            }
        }
    }

    private static final class Page {
        private final short[] height = new short[PAGE], light = new short[PAGE];
        private final int[] foliage = new int[PAGE], grass = new int[PAGE], water = new int[PAGE];

        boolean matches(int dst, short[] h, short[] l, int[] f, int[] g, int[] w, int src) {
            int end = src + STRIP;
            int stop = dst + STRIP;
            return Arrays.equals(h, src, end, height, dst, stop)
                    && Arrays.equals(l, src, end, light, dst, stop)
                    && Arrays.equals(f, src, end, foliage, dst, stop)
                    && Arrays.equals(g, src, end, grass, dst, stop)
                    && Arrays.equals(w, src, end, water, dst, stop);
        }

        void copy(int dst, short[] h, short[] l, int[] f, int[] g, int[] w, int src) {
            System.arraycopy(h, src, height, dst, STRIP);
            System.arraycopy(l, src, light, dst, STRIP);
            System.arraycopy(f, src, foliage, dst, STRIP);
            System.arraycopy(g, src, grass, dst, STRIP);
            System.arraycopy(w, src, water, dst, STRIP);
        }
    }
}

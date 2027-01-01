package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.gtlcore.gtlcore.client.preview.SparsePreviewShape;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;

/** Reuse the read-only geometry JEI already enumerated. Retain no world, entity, mesh or
 * widget. Runs end at an exclusive linear XYZ index and distinguish null from explicit air. */
public final class PreviewGeometry {
    private static final long LIMIT = 48L << 20;
    private static final LinkedHashMap<MultiblockMachineDefinition, Entry> INDEX = new LinkedHashMap<>(32, .75f, true);
    private static long weight, generation;
    private record Entry(List<Page> pages, long bytes) {}

    private PreviewGeometry() {}

    public static synchronized void invalidate(MultiblockMachineDefinition definition) {
        generation++;
        if (definition == null) {
            INDEX.clear();
            weight = 0;
        } else {
            Entry previous = INDEX.remove(definition);
            if (previous != null) weight -= previous.bytes;
        }
    }

    static synchronized long weight() { return weight; }

    static synchronized List<Page> lookup(MultiblockMachineDefinition definition) {
        var entry = INDEX.get(definition);
        return entry == null ? null : entry.pages;
    }

    static void index(MultiblockMachineDefinition definition, List<MultiblockShapeInfo> shapes) {
        // Leave cheap shapes to Core. Otherwise thousands of small variants evict the large
        // sparse patterns for which cold generation can block the render thread for seconds.
        if (shapes.stream().noneMatch(PreviewGeometry::large)) return;
        long ticket;
        synchronized (PreviewGeometry.class) { ticket = generation; }
        List<Page> pages = new ArrayList<>();
        long bytes = 128;
        for (var shape : shapes) {
            if (shape == null) continue;
            var page = pack(shape.getBlocks(), LIMIT - bytes);
            if (page == null) {
                com.gtl.enhancedcore.GTLEnhancedcore.LOGGER.debug("Preview geometry using native fallback: {}", definition.getId());
                return;
            }
            bytes += 192L + page.runs.bytes() + 512L * page.palette.length;
            if (bytes > LIMIT) return;
            pages.add(page);
        }
        if (pages.isEmpty()) return;
        synchronized (PreviewGeometry.class) {
            if (ticket != generation) return;
            var old = INDEX.remove(definition);
            if (old != null) weight -= old.bytes;
            while (weight + bytes > LIMIT) weight -= INDEX.pollFirstEntry().getValue().bytes;
            INDEX.put(definition, new Entry(List.copyOf(pages), bytes));
            weight += bytes;
        }
    }

    private static boolean large(MultiblockShapeInfo shape) {
        if (shape == null) return false;
        var blocks = shape.getBlocks();
        return blocks.length != 0 && blocks[0] != null && blocks[0].length != 0 && blocks[0][0] != null
                && (long) blocks.length * blocks[0].length * blocks[0][0].length >= 32_768;
    }

    private static Page pack(BlockInfo[][][] blocks, long budget) {
        if (blocks.length == 0 || blocks[0] == null || blocks[0].length == 0 || blocks[0][0] == null) return null;
        int height = blocks[0].length, depth = blocks[0][0].length;
        if (depth == 0 || (long) height * depth > Integer.MAX_VALUE / blocks.length) return null;
        var ids = new IdentityHashMap<Object, Integer>();
        var palette = new ArrayList<BlockInfo>();
        var runs = new Runs(blocks.length * height * depth);
        int total = 0, previous = -1, count = 0;
        BlockInfo last = null;
        // Some sparse shapes fill every unoccupied row with the same array.
        // Check the first row once, without retaining any shape in the cache.
        BlockInfo[] emptyRow = blocks[0][0];
        for (BlockInfo cell : emptyRow) {
            if (cell != null) { emptyRow = null; break; }
        }
        boolean visible = false;
        for (var slab : blocks) {
            if (slab == null || slab.length != height) return null;
            for (var row : slab) {
                if (row == null || row.length != depth) return null;
                // Only extend an existing null run. Keep the initial palette entry
                // and every boundary after a non-null cell, including explicit air.
                if (row == emptyRow && previous >= 0 && last == null) {
                    total += depth;
                    continue;
                }
                for (var info : row) {
                    if (total == 0 || info != last) {
                        // The staged scanner uses only the state for ordinary display blocks. Keep
                        // explicit air and controller tags, stacks and placement callback distinct.
                        var state = info == null ? null : info.getBlockState();
                        boolean plain = state != null && !state.isAir() && !(state.getBlock() instanceof IMachineBlock machine
                                && machine.getDefinition() instanceof MultiblockMachineDefinition);
                        Object key = plain ? state : info;
                        Integer id = ids.get(key);
                        if (id == null) {
                            if (!plain && info != null && info.getClass() != BlockInfo.class) return null;
                            id = palette.size();
                            ids.put(key, id);
                            palette.add(plain ? new BlockInfo(state, false) : info == null ? null : SparsePreviewShape.copy(info));
                        }
                        if (previous >= 0 && previous != id) runs.add(total, previous);
                        if (runs.bytes() + 512L * palette.size() > budget) return null;
                        last = info;
                        previous = id;
                        visible = info != null && !EmptyPreviewCells.empty(info);
                    }
                    if (visible) count++;
                    total++;
                }
            }
        }
        runs.add(total, previous);
        runs.trim();
        return new Page(null, height, depth, runs, palette.toArray(BlockInfo[]::new), count);
    }

    // Store an absolute end and palette id in one int when the page leaves enough high bits.
    // Unusual palettes promote once to the original 64-bit form without splitting a run.
    static final class Runs {
        private final int endBits, endMask;
        private IntArrayList packed = new IntArrayList();
        private LongArrayList wide;

        Runs(int cells) {
            endBits = Integer.SIZE - Integer.numberOfLeadingZeros(cells);
            endMask = -1 >>> (Integer.SIZE - endBits);
        }

        void add(int end, int id) {
            if (packed != null) {
                if ((id >>> (Integer.SIZE - endBits)) == 0) {
                    packed.add((id << endBits) | end);
                    return;
                }
                wide = new LongArrayList(packed.size() + 1);
                for (int i = 0; i < packed.size(); i++) wide.add(get(i));
                packed = null;
            }
            wide.add(((long) end << Integer.SIZE) | id);
        }

        long get(int index) {
            if (packed == null) return wide.getLong(index);
            int value = packed.getInt(index);
            return ((long) (value & endMask) << Integer.SIZE) | (value >>> endBits);
        }

        int size() { return packed == null ? wide.size() : packed.size(); }
        long bytes() { return (long) size() * (packed == null ? Long.BYTES : Integer.BYTES); }
        private void trim() {
            if (packed == null) wide.trim();
            else packed.trim();
        }
    }

    record Page(BlockInfo[][][] source, int height, int depth, Runs runs, BlockInfo[] palette, int visible) {
        static Page nativePage(MultiblockShapeInfo shape) {
            return new Page(shape.getBlocks(), 0, 0, null, null, 16);
        }

        BlockInfo at(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0) return null;
            if (source != null) return x < source.length && source[x] != null && y < source[x].length
                    && source[x][y] != null && z < source[x][y].length ? source[x][y][z] : null;
            if (y >= height || z >= depth) return null;
            long index = ((long) x * height + y) * depth + z;
            int lo = 0, hi = runs.size();
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if ((runs.get(mid) >>> 32) <= index) lo = mid + 1;
                else hi = mid;
            }
            return lo == runs.size() ? null : palette[(int) runs.get(lo)];
        }
    }
}

package com.gtl.enhancedcore.common.performance.structure;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;

/** Own the bounds with the live positions, including direct edits by other mods. */
public final class StructureHeight extends LongOpenHashSet {
    private int minY = Integer.MAX_VALUE;
    private int maxY = Integer.MIN_VALUE;

    public StructureHeight() {}

    public StructureHeight(int expected) {
        super(expected);
    }

    @Override
    public boolean add(long packed) {
        if (!super.add(packed)) return false;
        int y = BlockPos.getY(packed);
        minY = Math.min(minY, y);
        maxY = Math.max(maxY, y);
        return true;
    }

    @Override
    public void clear() {
        super.clear();
        minY = Integer.MAX_VALUE;
        maxY = Integer.MIN_VALUE;
    }

    // Removal can only leave a wider range, so no rescan is needed. A foreign
    // replacement has no known bounds and always goes through the original test.
    public static boolean outside(LongOpenHashSet positions, int y) {
        return positions instanceof StructureHeight range && (y < range.minY || y > range.maxY);
    }
}

package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gtl.enhancedcore.common.structure.NeutronActivatorY1;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import java.util.AbstractList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;

/** Native Y1 pages are indexed by legal tube count, not by 197 eagerly allocated patterns. */
final class NeutronHeightPages extends AbstractList<PreviewGeometry.Page> {
    private final BlockPattern pattern;
    private final int min, size;
    private final LinkedHashMap<Integer, Runnable> retained = new LinkedHashMap<>();
    private NeutronHeightPages(BlockPattern pattern) {
        this.pattern = pattern;
        this.min = pattern.aisleRepetitions[3][0];
        this.size = pattern.aisleRepetitions[3][1] - min + 1;
    }
    static boolean supports(MultiblockMachineDefinition definition) { return create(definition) != null; }
    static NeutronHeightPages create(MultiblockMachineDefinition definition) {
        if (!NeutronActivatorY1.ID.equals(definition.getId())) return null;
        BlockPattern pattern = definition.getPatternFactory().get();
        if (!StructurePatterns.usesReplacement(definition) || pattern == null ||
                pattern.aisleRepetitions.length != 7) return null;
        for (int i=0; i<7; i++) {
            int[] range = pattern.aisleRepetitions[i];
            if (range.length != 2 || range[0] != (i==3 ? 4 : 1) || range[1] != (i==3 ? 200 : 1)) return null;
        }
        return new NeutronHeightPages(pattern);
    }
    @Override public int size() { return size; }
    @Override public PreviewGeometry.Page get(int index) {
        int h = min + Objects.checkIndex(index, size);
        return PreviewGeometry.Page.nativePage(new MultiblockShapeInfo(pattern.getPreview(new int[]{1,1,1,h,1,1,1})));
    }
    void completed(int index, TrackedDummyWorld world, Map<BlockPos, BlockInfo> blocks, Object[] patterns) {
        // Keep only four visited dummy regions, with all presentation under the standard staged scheduler.
        retained.put(index, () -> {
            Object old = patterns[index];
            patterns[index] = null;
            for (var p : blocks.keySet()) world.removeBlock(p);
            if (old instanceof PreviewPatternMemory memory) memory.enhanced$releasePreviewMemory();
        });
        if (retained.size() > 4) {
            var it = retained.entrySet().iterator();
            var entry = it.next();
            var discard = entry.getValue();
            it.remove();
            discard.run();
        }
    }
    void release() { retained.values().forEach(Runnable::run); retained.clear(); }
}


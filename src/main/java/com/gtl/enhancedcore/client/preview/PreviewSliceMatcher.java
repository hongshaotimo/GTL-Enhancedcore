package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.mixin.gtlcore.client.PreviewSliceInvoker;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.api.pattern.PatternMatchLayout;
import org.gtlcore.gtlcore.client.preview.PreviewBlockPosHash;
import org.gtlcore.gtlcore.mixin.gtm.api.machine.IMultiblockStateInvoker;

/** Yield between actual Core slice checks, never inside a predicate. Only the first, unflipped
 * fixed-layout attempt of a fresh, private dummy controller is eligible. Any retry goes back to
 * the widget's complete matcher; no partial state can reach the formation callback. */
final class PreviewSliceMatcher {
    private final MultiblockState state;
    private final PreviewSliceInvoker matcher;
    private final TraceabilityPredicate[][][] cells;
    private final int[] center;
    private final BlockPos origin, ax, ay, az;
    private int slice;
    private boolean matched;
    private final Direction front, up;

    static PreviewSliceMatcher begin(IMultiController controller, int size) {
        if (size < 8192 || !(controller.self().getLevel() instanceof TrackedDummyWorld)) return null;
        var state = controller.getMultiblockState();
        if (state.getController() != controller) return null;
        var pattern = EmptyPreviewCells.forWidget(controller);
        if (pattern == null || (pattern.getClass() != BlockPattern.class && pattern.getClass() != AdvancedBlockPattern.class
                && !(pattern instanceof EmptyPreviewCells.CheckedPattern))) return null;
        var groups = ((org.gtlcore.gtlcore.api.pattern.BlockPatternAccessor) pattern).gtlcore$groups();
        if (groups != null && groups.isGrouped()) return null;
        for (var range : pattern.aisleRepetitions) if (range[0] != 1 || range[1] != 1) return null;
        var access = (BlockPatternAccessor) pattern;
        var center = access.enhanced$getCenterOffset();
        if (center[3] != center[4] || access.gtlEnhancedcore$getBlockMatches().length != pattern.aisleRepetitions.length) return null;
        var machine = controller.self();
        var front = controller.hasFrontFacing() ? machine.getFrontFacing() : Direction.SOUTH;
        var up = machine.getUpwardsFacing();
        if (pattern instanceof EmptyPreviewCells.CheckedPattern checked
                && !checked.airClear(machine.getPos(), front, up, false)) return null;
        return new PreviewSliceMatcher(state, access, machine.getPos(), front, up, size);
    }

    private PreviewSliceMatcher(MultiblockState state, BlockPatternAccessor access, BlockPos origin,
            Direction front, Direction up, int size) {
        this.state = state;
        this.matcher = (PreviewSliceInvoker) access;
        this.cells = access.gtlEnhancedcore$getBlockMatches();
        this.center = access.enhanced$getCenterOffset();
        this.origin = origin;
        this.front = front; this.up = up;
        ax = access.enhanced$chamberOffset(1, 0, 0, front, up, false);
        ay = access.enhanced$chamberOffset(0, 1, 0, front, up, false);
        az = access.enhanced$chamberOffset(0, 0, 1, front, up, false);
        ((IMultiblockStateInvoker) state).cleanState();
        state.cache = new LongOpenHashSet(size);
        state.getMatchContext().set("predicates", new Object2ObjectOpenCustomHashMap<BlockPos, TraceabilityPredicate>(
                size, PreviewBlockPosHash.INSTANCE));
        state.getMatchContext().set("ioMap", new Long2ObjectOpenHashMap<>(size));
    }

    boolean advance(long deadline) {
        try (var foundation = EarthborePreviewFoundation.open(state, (BlockPatternAccessor) matcher, origin, front, up, false)) {
            return advanceNative(deadline);
        }
    }

    private boolean advanceNative(long deadline) {
        while (slice < cells.length) {
            if (System.nanoTime() >= deadline) return false;
            // Build only this aisle's traversal. The Z coordinate is passed separately by Core.
            var row = cells[slice];
            var layout = new PatternMatchLayout(new TraceabilityPredicate[][][]{row}, row[0].length, row.length, center);
            var traversal = new PatternMatchLayout.Traversal(layout, origin, ax, ay, az);
            if (!matcher.enhanced$matchSlice(state, traversal, true, 0, slice - center[4])) return true;
            slice++;
        }
        if (!matcher.enhanced$globalCounts(state)) return true;
        int[] repetitions = new int[cells.length];
        Arrays.fill(repetitions, 1);
        state.setError(null);
        state.setNeededFlip(false);
        state.getMatchContext().set("gtlcore:matched_repetitions", repetitions);
        state.getMatchContext().set("gtlcore:matched_min_z", -center[4]);
        matched = true;
        return true;
    }

    boolean matched() { return matched; }
}

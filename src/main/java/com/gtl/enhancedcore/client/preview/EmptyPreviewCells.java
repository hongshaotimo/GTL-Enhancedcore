package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import java.util.IdentityHashMap;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.utils.datastructure.ModuleRenderInfo;

/** Sparse storage for a virtual, initially empty preview region. Never mutate a shared shape or pattern. */
public final class EmptyPreviewCells {
    private EmptyPreviewCells() {}

    static boolean empty(BlockInfo info) {
        return info.getClass() == BlockInfo.class && info.getBlockState() == Blocks.AIR.defaultBlockState()
                && !info.hasBlockEntity() && info.getItemStackForm().isEmpty();
    }

    private static boolean airOnly(TraceabilityPredicate cell) {
        return cell != null && cell.getClass() == TraceabilityPredicate.class && !cell.isController
                && cell.limited.isEmpty() && cell.common.size() == 1 && cell.common.getFirst() == SimplePredicate.AIR;
    }

    /** Called exclusively by the widget's host and module matchers. Unknown subclasses retain their own matcher. */
    public static BlockPattern forWidget(IMultiController controller) {
        var original = controller.getPattern();
        if (original == null || !(controller.self().getLevel() instanceof TrackedDummyWorld world)
                || (original.getClass() != BlockPattern.class && original.getClass() != AdvancedBlockPattern.class)) return original;
        var access = (BlockPatternAccessor) original;
        var matches = access.gtlEnhancedcore$getBlockMatches();
        var groups = ((org.gtlcore.gtlcore.api.pattern.BlockPatternAccessor) original).gtlcore$groups();
        boolean fixed = groups == null || !groups.isGrouped();
        for (var repeats : original.aisleRepetitions) fixed &= repeats[0] == 1 && repeats[1] == 1;
        // Variable aisles must still test every air cell, but air contributes no material or socket.
        var skip = fixed ? Predicates.any() : new TraceabilityPredicate(SimplePredicate.AIR) {
            @Override public boolean addCache() { return false; }
        };
        var copy = matches.clone();
        var sharedRows = new IdentityHashMap<TraceabilityPredicate[], TraceabilityPredicate[]>();
        boolean changed = false;
        for (int z = 0; z < matches.length; z++) {
            for (int y = 0; y < matches[z].length; y++) {
                var source = matches[z][y];
                var sparse = sharedRows.computeIfAbsent(source, row -> withoutAir(row, skip));
                if (source == sparse) continue;
                if (copy[z] == matches[z]) copy[z] = matches[z].clone();
                copy[z][y] = sparse;
                changed = true;
            }
        }
        if (!changed) return original;
        var center = access.enhanced$getCenterOffset().clone();
        var result = fixed ? new CheckedPattern(copy, original, center, world)
                : new BlockPattern(copy, original.structureDir, original.aisleRepetitions, center);
        if (groups != null) ((org.gtlcore.gtlcore.api.pattern.BlockPatternAccessor) result).gtlcore$setGroups(groups);
        return result;
    }

    private static TraceabilityPredicate[] withoutAir(TraceabilityPredicate[] row, TraceabilityPredicate skip) {
        var result = row;
        for (int x = 0; x < row.length; x++) {
            if (!airOnly(row[x])) continue;
            if (result == row) result = row.clone();
            result[x] = skip;
        }
        return result;
    }

    /** Prove that no occupied position intersects required air for this exact orientation, including retries. */
    static final class CheckedPattern extends BlockPattern {
        private final BlockPattern original;
        private final TrackedDummyWorld world;

        CheckedPattern(TraceabilityPredicate[][][] cells, BlockPattern original, int[] center, TrackedDummyWorld world) {
            super(cells, original.structureDir, original.aisleRepetitions, center);
            this.original = original;
            this.world = world;
        }

        @Override public boolean checkPatternAt(MultiblockState state, BlockPos pos, Direction front, Direction up,
                                                boolean flipped, boolean savePredicates) {
            try (var foundation = EarthborePreviewFoundation.open(state, (BlockPatternAccessor) original,
                    pos, front, up, flipped)) {
                if (!airClear(pos, front, up, flipped))
                    return original.checkPatternAt(state, pos, front, up, flipped, savePredicates);
                return super.checkPatternAt(state, pos, front, up, flipped, savePredicates);
            }
        }

        boolean airClear(BlockPos pos, Direction front, Direction up, boolean flipped) {
            var access = (BlockPatternAccessor) original;
            var cells = access.gtlEnhancedcore$getBlockMatches();
            var ax = access.enhanced$chamberOffset(1, 0, 0, front, up, flipped);
            var ay = access.enhanced$chamberOffset(0, 1, 0, front, up, flipped);
            var az = access.enhanced$chamberOffset(0, 0, 1, front, up, flipped);
            for (var point : world.renderedBlocks.keySet()) {
                int dx = point.getX() - pos.getX(), dy = point.getY() - pos.getY(), dz = point.getZ() - pos.getZ();
                int z = centerOffset[4] + dot(az, dx, dy, dz);
                if (z < 0 || z >= cells.length) continue;
                int y = centerOffset[1] + dot(ay, dx, dy, dz);
                if (y < 0 || y >= cells[z].length) continue;
                int x = centerOffset[0] + dot(ax, dx, dy, dz);
                if (x >= 0 && x < cells[z][y].length && airOnly(cells[z][y][x]) && !world.getBlockState(point).isAir())
                    return false;
            }
            return true;
        }
    }

    private static int dot(BlockPos axis, int x, int y, int z) {
        return axis.getX() * x + axis.getY() * y + axis.getZ() * z;
    }

    /** Preserve explicit air wherever a module temporarily masks a host or a preceding module, and vice versa. */
    static MultiblockShapeInfo module(MultiblockMachineDefinition definition, MultiblockShapeInfo shape,
            BlockPos origin, Direction front, Direction up, boolean flip, TrackedDummyWorld world,
            PreviewGeometry.Page host, BlockPos region, Map<BlockPos, BlockInfo> blocks, Map<BlockPos, BlockInfo> restore) {
        var cells = shape.getBlocks();
        BlockPos controller = null;
        for (int x = 0; x < cells.length; x++) for (int y = 0; y < cells[x].length; y++) {
            var row = cells[x][y];
            for (int z = 0; z < row.length; z++) if (row[z] != null
                    && row[z].getBlockState().getBlock() instanceof MetaMachineBlock block && block.definition == definition)
                controller = new BlockPos(x, y, z);
        }
        if (controller == null) return shape;
        var ax = ModuleRenderInfo.applyGTTransform(new BlockPos(1, 0, 0), front, up, flip);
        var ay = ModuleRenderInfo.applyGTTransform(new BlockPos(0, 1, 0), front, up, flip);
        var az = ModuleRenderInfo.applyGTTransform(new BlockPos(0, 0, 1), front, up, flip);
        var base = origin.subtract(ModuleRenderInfo.applyGTTransform(controller, front, up, flip));
        var point = new BlockPos.MutableBlockPos();
        var result = cells.clone();
        for (int x = 0; x < cells.length; x++) for (int y = 0; y < cells[x].length; y++) {
            var row = cells[x][y];
            point.set(base.getX()+ax.getX()*x+ay.getX()*y, base.getY()+ax.getY()*x+ay.getY()*y,
                    base.getZ()+ax.getZ()*x+ay.getZ()*y);
            for (int z = 0; z < row.length; z++, point.move(az)) {
                if (row[z] == null) continue;
                if (empty(row[z]) && !world.renderedBlocks.containsKey(point)) {
                    if (result[x] == cells[x]) result[x] = cells[x].clone();
                    if (result[x][y] == row) result[x][y] = row.clone();
                    result[x][y][z] = null;
                    continue;
                }
                int a = point.getX() - region.getX(), b = point.getY() - region.getY(), c = point.getZ() - region.getZ();
                var original = host.at(a, b, c);
                if (original != null) {
                    // Use the same normalized BlockInfo as the main scan. Explicit air was skipped there.
                    restore.putIfAbsent(point.immutable(), empty(original) ? original : blocks.get(point));
                }
            }
        }
        return new MultiblockShapeInfo(result);
    }
}

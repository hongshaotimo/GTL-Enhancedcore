package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.block.BlockProperties;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.ref.WeakReference;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

/** Only records the still-owned blocks which may need final facing after new neighbors arrive. */
final class TerminalBuildFaces {
    private final Long2ObjectLinkedOpenHashMap<Update> directions = new Long2ObjectLinkedOpenHashMap<>();
    private final LongOpenHashSet unloaded = new LongOpenHashSet();

    record Update(BlockPos pos, BlockState before, WeakReference<BlockEntity> entity,
                  WeakReference<LevelChunk> chunk) {
        long chunkKey() { return ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4); }

        boolean current(ServerLevel level) {
            var owner = chunk.get();
            if (owner == null || owner != level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4)
                    || !samePlacement(before, level.getBlockState(pos))) return false;
            return entity == null || (entity.get() != null && entity.get() == level.getBlockEntity(pos));
        }
    }

    static boolean tickFlagOnly(BlockState before, BlockState after) {
        return before != null && before != after && before.getBlock() == after.getBlock()
                && before.getBlock() instanceof IMachineBlock
                && before.hasProperty(BlockProperties.SERVER_TICK)
                && before.setValue(BlockProperties.SERVER_TICK, after.getValue(BlockProperties.SERVER_TICK)) == after;
    }

    private static boolean samePlacement(BlockState before, BlockState after) {
        return before == after || tickFlagOnly(before, after);
    }

    static boolean directional(BlockState state) {
        return state.hasProperty(BlockStateProperties.FACING) || state.hasProperty(BlockStateProperties.HORIZONTAL_FACING);
    }

    static Update takeOwnership(ServerLevel level, BlockPos pos, BlockState state) {
        if (!directional(state)) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var entity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        if (state.hasBlockEntity() && entity == null) return null;
        if (entity instanceof IMachineBlockEntity holder && holder.getMetaMachine() instanceof IMultiController) return null;
        return new Update(pos, state, entity == null ? null : new WeakReference<>(entity), new WeakReference<>(chunk));
    }

    void add(Update update) { directions.put(update.pos.asLong(), update); }

    void changed(long pos) { directions.remove(pos); }

    void chunkUnloaded(long key) { unloaded.add(key); }

    boolean lostChunk(Update update) { return unloaded.contains(update.chunkKey()); }

    boolean owns(Update update, ServerLevel level) { return !lostChunk(update) && update.current(level); }

    boolean done() { return directions.isEmpty(); }

    Update peek() { return directions.get(directions.firstLongKey()); }

    // Remove before writing so our own markAndNotifyBlock cannot invalidate the write.
    void advance() { directions.removeFirst(); }

    Long2ObjectLinkedOpenHashMap<Update> save(int maximum) {
        var copy = new Long2ObjectLinkedOpenHashMap<Update>(Math.min(maximum, directions.size()));
        int remaining = maximum;
        for (var update : directions.values()) {
            if (remaining-- == 0) break;
            if (!unloaded.contains(update.chunkKey())) copy.put(update.pos.asLong(), update);
        }
        return copy;
    }

    static BlockState target(TerminalBuildPatternAccessor access, BlockPos pos, BlockState state, Direction front,
                             BiPredicate<BlockPos, Direction> free) {
        BlockState[] result = {state};
        access.enhanced$resetFacing(pos, state, front, free, next -> result[0] = next);
        return result[0];
    }
}

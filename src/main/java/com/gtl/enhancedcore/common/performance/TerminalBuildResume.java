package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Short-lived ownership evidence, not a queued action or saved player data. */
final class TerminalBuildResume {
    private static final int MAX_UPDATES = 1024;
    private static final long TTL = 600;
    private final WeakReference<ServerLevel> world;
    private final WeakReference<IMultiController> owner;
    private final WeakReference<TraceabilityPredicate[][][]> shape;
    private final UUID player;
    private final BlockPos origin;
    private final Direction front, up;
    private final boolean flipped, planFlip;
    private final int[] order;
    private final long deadline;
    private final Long2ObjectLinkedOpenHashMap<TerminalBuildFaces.Update> updates;
    private final LongOpenHashSet chunks = new LongOpenHashSet();

    TerminalBuildResume(ServerLevel level, BlockPos origin, UUID player, IMultiController owner,
                        TraceabilityPredicate[][][] shape, int[] order, Direction front, Direction up,
                        boolean flipped, boolean planFlip, TerminalBuildFaces faces) {
        world = new WeakReference<>(level);
        this.owner = new WeakReference<>(owner);
        this.shape = new WeakReference<>(shape);
        this.player = player;
        this.origin = origin;
        this.front = front;
        this.up = up;
        this.flipped = flipped;
        this.planFlip = planFlip;
        // The private slice order is never mutated by either cursor.
        this.order = order;
        deadline = level.getGameTime() + TTL;
        updates = faces.save(MAX_UPDATES);
        chunks.add(ChunkPos.asLong(origin.getX() >> 4, origin.getZ() >> 4));
        for (var update : updates.values()) chunks.add(update.chunkKey());
    }

    boolean expired() {
        var level = world.get();
        return level == null || level.getGameTime() >= deadline || owner.get() == null || shape.get() == null || updates.isEmpty();
    }

    boolean sameWorld(ServerLevel level) { return world.get() == level; }

    boolean sameTarget(ServerLevel level, BlockPos pos) { return sameWorld(level) && origin.equals(pos); }

    boolean matches(ServerLevel level, BlockPos pos, UUID player, IMultiController controller,
                    TraceabilityPredicate[][][] cells, int[] order, Direction front, Direction up,
                    boolean flipped, boolean planFlip) {
        return !expired() && sameTarget(level, pos) && this.player.equals(player) && owner.get() == controller
                && shape.get() == cells && this.front == front && this.up == up && this.flipped == flipped
                && this.planFlip == planFlip && Arrays.equals(this.order, order);
    }

    void transfer(ServerLevel level, TerminalBuildFaces faces) {
        // Do not inspect blocks on submission. Revalidation is budgeted when each
        // pending facing is reached, under the same lock, permission and chunk checks.
        if (sameWorld(level)) for (var update : updates.values()) faces.add(update);
    }

    boolean changed(ServerLevel level, BlockPos pos) {
        if (!sameWorld(level)) return false;
        if (origin.equals(pos)) return true;
        updates.remove(pos.asLong());
        return updates.isEmpty();
    }

    boolean unloaded(ServerLevel level, long chunk) { return sameWorld(level) && chunks.contains(chunk); }
}

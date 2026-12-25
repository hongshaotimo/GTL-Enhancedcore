package com.gtl.enhancedcore.common.util;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.WitherSkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.BiConsumer;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlockReplacementTransaction {
    public enum Result { PLACED, PLACED_WITH_WARNING, CANCELED, INSUFFICIENT, FAILED }
    public enum PlacementFailure { UNAVAILABLE, ACCESS, SNAPSHOT, ACTION_REJECTED, EVENT_CANCELED, EDITED, BLOCK_CHANGED, CHARGE }

    private static final ThreadLocal<Capture> ACTIVE = new ThreadLocal<>();

    private BlockReplacementTransaction() {}

    /** Observe writes performed by other code while a terminal placement awaits Forge approval.
     * Only the server thread that owns this provisional placement can report such a change. */
    public static boolean terminalBlockChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        Capture capture = ACTIVE.get();
        if (capture == null || capture.level != level) return false;
        if (capture.approving && capture.positions.contains(pos)) {
            if (capture.edited == null) capture.edited = new HashSet<>();
            capture.edited.add(pos.immutable());
            return false; // a Forge listener's edit is not part of our transaction
        }
        var rollback = capture.rollback;
        if (rollback != null && level.restoringBlockSnapshots && rollback.pos.equals(pos)
                && rollback.before == before && rollback.after == after && level.getBlockState(pos) == after) {
            // Consume this exact restore's notification before its neighbour callbacks.
            // No blanket ignore for the rollback phase, this position, or the entire job.
            capture.rollback = null;
            return true;
        }
        return false;
    }

    public static Result replace(ServerLevel level, ServerPlayer player, BlockPos position, BlockState replacement,
                                 ItemStack material, BooleanSupplier charge) {
        return commit(level, player, position, replacement, material, charge, null, null, null);
    }

    /** Run BlockItem.place or a state-only update inside the same Forge capture/commit boundary.
     * The caller supplies a detached item and debits live storage only after placement approval. */
    public static Result place(ServerLevel level, ServerPlayer player, BlockPos position, BlockState expected,
                               BooleanSupplier action, Predicate<BlockPos> allowed, BooleanSupplier charge) {
        return commit(level, player, position, expected, ItemStack.EMPTY, charge, action, allowed, null);
    }

    public static Result place(ServerLevel level, ServerPlayer player, BlockPos position, BlockState expected,
                               BooleanSupplier action, Predicate<BlockPos> allowed, BooleanSupplier charge,
                               BiConsumer<PlacementFailure, BlockPos> failure) {
        return commit(level, player, position, expected, ItemStack.EMPTY, charge, action, allowed, failure);
    }

    private static Result failed(Result result, PlacementFailure why, BlockPos pos,
                                 BiConsumer<PlacementFailure, BlockPos> details) {
        if (details != null) details.accept(why, pos.immutable());
        return result;
    }

    private static Result commit(ServerLevel level, ServerPlayer player, BlockPos position, BlockState replacement,
                                 ItemStack material, BooleanSupplier charge, BooleanSupplier action,
                                 Predicate<BlockPos> allowed, BiConsumer<PlacementFailure, BlockPos> details) {
        if (!level.getServer().isSameThread() || !level.isLoaded(position)
                || level.captureBlockSnapshots || level.restoringBlockSnapshots || ACTIVE.get() != null)
            return failed(Result.FAILED, PlacementFailure.UNAVAILABLE, position, details);
        if (allowed != null && !allowed.test(position)) return failed(Result.CANCELED, PlacementFailure.ACCESS, position, details);
        BlockSnapshot original;
        try {
            original = BlockSnapshot.create(level.dimension(), level, position, 3);
        } catch (RuntimeException failure) {
            GTLEnhancedcore.LOGGER.warn("Replacement snapshot failed at {}", position, failure);
            return failed(Result.FAILED, PlacementFailure.SNAPSHOT, position, details);
        }
        int snapshotStart = level.capturedBlockSnapshots.size();
        Capture capture = new Capture(level, position, snapshotStart);
        List<BlockSnapshot> snapshots = null;
        boolean committed = false;
        boolean deferredInitializer = action == null && replacement.getBlock() instanceof WitherSkullBlock;
        ACTIVE.set(capture);
        try {
            level.captureBlockSnapshots = true;
            if (action != null) {
                if (!action.getAsBoolean()) return failed(Result.FAILED, PlacementFailure.ACTION_REJECTED, position, details);
            } else {
                if (!level.setBlock(position, replacement, 3)) return Result.FAILED;
                // Match BlockItem.place: restore item-carried BE data before setPlacedBy, including its OP check.
                BlockItem.updateCustomBlockEntityTag(level, player, position, material);
                if (!deferredInitializer) replacement.getBlock().setPlacedBy(level, position, replacement, player, material.copyWithCount(1));
            }
            level.captureBlockSnapshots = false;
            snapshots = captured(level, snapshotStart, original);
            for (BlockSnapshot snapshot : snapshots) capture.positions.add(snapshot.getPos());
            if (level.capturedBlockSnapshots.size() > snapshotStart)
                level.capturedBlockSnapshots.subList(snapshotStart, level.capturedBlockSnapshots.size()).clear();
            if (allowed != null) {
                capture.approving = true;
                for (BlockSnapshot snapshot : snapshots) {
                    if (!snapshot.getPos().equals(position) && !allowed.test(snapshot.getPos())) return failed(Result.CANCELED, PlacementFailure.ACCESS, snapshot.getPos(), details);
                }
            }
            boolean canceled = snapshots.size() > 1
                    ? ForgeEventFactory.onMultiBlockPlace(player, snapshots, Direction.UP)
                    : ForgeEventFactory.onBlockPlace(player, original, Direction.UP);
            if (canceled) return failed(Result.CANCELED, PlacementFailure.EVENT_CANCELED, position, details);
            if (allowed != null) {
                for (BlockSnapshot snapshot : snapshots) {
                    if (!allowed.test(snapshot.getPos())) return failed(Result.CANCELED, PlacementFailure.ACCESS, snapshot.getPos(), details);
                }
                if (capture.edited != null) return failed(Result.CANCELED, PlacementFailure.EDITED, capture.edited.iterator().next(), details);
                capture.approving = false;
            }
            if (level.getBlockState(position).getBlock() != replacement.getBlock()) return failed(Result.FAILED, PlacementFailure.BLOCK_CHANGED, position, details);
            if (!charge.getAsBoolean()) return failed(Result.INSUFFICIENT, PlacementFailure.CHARGE, position, details);
            committed = true;
            boolean warned = false;
            for (BlockSnapshot snapshot : snapshots) {
                BlockState current = level.getBlockState(snapshot.getPos());
                try {
                    current.onPlace(level, snapshot.getPos(), snapshot.getReplacedBlock(), false);
                } catch (RuntimeException failure) {
                    warned = true;
                    GTLEnhancedcore.LOGGER.warn("Replacement committed at {}; block callback failed without rollback or refund", snapshot.getPos(), failure);
                }
                try {
                    level.markAndNotifyBlock(snapshot.getPos(), level.getChunkAt(snapshot.getPos()),
                            snapshot.getReplacedBlock(), level.getBlockState(snapshot.getPos()), snapshot.getFlag(), 512);
                } catch (RuntimeException failure) {
                    warned = true;
                    GTLEnhancedcore.LOGGER.warn("Replacement committed at {}; neighbor notification failed without rollback or refund", snapshot.getPos(), failure);
                }
            }
            if (deferredInitializer) {
                try {
                    replacement.getBlock().setPlacedBy(level, position, replacement, player, material.copyWithCount(1));
                } catch (RuntimeException failure) {
                    warned = true;
                    GTLEnhancedcore.LOGGER.warn("Replacement committed at {}; deferred block initialization failed without refund", position, failure);
                }
            }
            return warned ? Result.PLACED_WITH_WARNING : Result.PLACED;
        } catch (RuntimeException failure) {
            if (action != null && !committed) throw failure; // do not continue a build after an uncertain debit
            GTLEnhancedcore.LOGGER.warn("Replacement transaction failed at {}", position, failure);
            return committed ? Result.PLACED_WITH_WARNING : Result.FAILED;
        } finally {
            level.captureBlockSnapshots = false;
            capture.approving = false;
            try {
                if (!committed && (action == null || snapshots != null || level.capturedBlockSnapshots.size() > snapshotStart)) {
                    level.restoringBlockSnapshots = true;
                    if (snapshots == null) snapshots = captured(level, snapshotStart, original);
                    for (int index = snapshots.size() - 1; index >= 0; index--) {
                        var snapshot = snapshots.get(index);
                        if (capture.edited != null && capture.edited.contains(snapshot.getPos())) continue;
                        var pos = snapshot.getPos();
                        var before = level.getBlockState(pos);
                        var after = snapshot.getReplacedBlock();
                        capture.rollback = new RollbackNotice(pos.immutable(), before, after);
                        try {
                            if (!snapshot.restore(true, false))
                                GTLEnhancedcore.LOGGER.error("Replacement rollback rejected at {}", pos);
                        } catch (RuntimeException failure) {
                            GTLEnhancedcore.LOGGER.error("Replacement rollback failed at {}", pos, failure);
                        } finally {
                            capture.rollback = null;
                            // A failed or intercepted restore may leave a persistent edit.
                            // Do not let the owning or any queued build use stale limits.
                            if (com.gtl.enhancedcore.common.performance.TerminalBuildTasks.tracking()
                                    && level.getBlockState(pos) != after)
                                com.gtl.enhancedcore.common.performance.TerminalBuildTasks.changed(level, pos, level.getBlockState(pos));
                        }
                    }
                }
            } finally {
                level.restoringBlockSnapshots = false;
                if (level.capturedBlockSnapshots.size() > snapshotStart)
                    level.capturedBlockSnapshots.subList(snapshotStart, level.capturedBlockSnapshots.size()).clear();
                ACTIVE.remove();
                if (!committed) {
                    for (ItemEntity drop : capture.drops) {
                        try {
                            if (!drop.isRemoved()) drop.discard();
                        } catch (RuntimeException failure) {
                            GTLEnhancedcore.LOGGER.error("Replacement rollback could not remove a staged container drop at {}", position, failure);
                        }
                    }
                }
                if (committed) {
                    for (ItemEntity drop : capture.drops) {
                        try {
                            if (drop.isAddedToWorld() || drop.isRemoved()) continue;
                            level.addFreshEntity(drop);
                        } catch (RuntimeException failure) {
                            GTLEnhancedcore.LOGGER.warn("Replacement container drop failed at {}; trying player inventory", position, failure);
                            if (!drop.isAddedToWorld() && !drop.isRemoved()
                                    && level.getEntity(drop.getUUID()) == null) {
                                ItemStack remaining = drop.getItem().copy();
                                try {
                                    if (!player.getInventory().add(remaining)) player.drop(remaining, false);
                                } catch (RuntimeException fallbackFailure) {
                                    GTLEnhancedcore.LOGGER.error("Replacement container drop fallback failed at {}", position, fallbackFailure);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static List<BlockSnapshot> captured(ServerLevel level, int start, BlockSnapshot original) {
        if (level.capturedBlockSnapshots.size() == start + 1) {
            var only = level.capturedBlockSnapshots.get(start);
            if (only.getPos().equals(original.getPos())) return List.of(only);
        }
        List<BlockSnapshot> snapshots = new ArrayList<>(level.capturedBlockSnapshots.subList(start, level.capturedBlockSnapshots.size()));
        if (snapshots.stream().noneMatch(snapshot -> snapshot.getPos().equals(original.getPos()))) snapshots.add(original);
        return snapshots;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void capturePendingDrop(EntityJoinLevelEvent event) {
        Capture capture = ACTIVE.get();
        if (capture != null && !capture.approving && !event.isCanceled() && event.getLevel() == capture.level
                && event.getEntity() instanceof ItemEntity item && capture.owns(item.blockPosition())) {
            capture.drops.add(item);
            event.setCanceled(true);
        }
    }

    private record RollbackNotice(BlockPos pos, BlockState before, BlockState after) {}

    private static final class Capture {
        private final ServerLevel level;
        private final int snapshotStart;
        private final Set<BlockPos> positions = new HashSet<>();
        private final List<ItemEntity> drops = new ArrayList<>();
        private Set<BlockPos> edited;
        private boolean approving;
        private RollbackNotice rollback;

        private Capture(ServerLevel level, BlockPos position, int snapshotStart) {
            this.level = level;
            this.snapshotStart = snapshotStart;
            positions.add(position.immutable());
        }

        private boolean owns(BlockPos position) {
            if (positions.contains(position)) return true;
            for (int index = snapshotStart; index < level.capturedBlockSnapshots.size(); index++) {
                if (level.capturedBlockSnapshots.get(index).getPos().equals(position)) return true;
            }
            return false;
        }
    }
}

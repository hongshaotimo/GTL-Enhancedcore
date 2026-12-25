package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchBackoff;
import com.gtl.enhancedcore.common.util.BlockReplacementTransaction;
import com.gtl.enhancedcore.common.util.BlockReplacementTransaction.Result;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.mixin.gtlcore.TerminalDismantlePatternAccessor;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.Protection;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fml.ModList;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import org.gtlcore.gtlcore.utils.DirectionalBlockStates;

final class TerminalBuildJob {
    private static final boolean CLAIMS = ModList.get().isLoaded("ftbchunks");
    final ServerLevel level;
    final ServerPlayer player;
    IMultiController controller;
    StructureSearchBackoff retries;
    final BlockPos origin;
    final TerminalBuildFaces faces = new TerminalBuildFaces();
    TerminalBuildLimits limits;
    private final TerminalBuildPatternAccessor access;
    private final AutoBuildSetting setting;
    private final InteractionHand hand;
    private final ItemStack authorizationStack;
    private final boolean creative, controllerFlip;
    private final Direction front, blockFacing, up;
    private final TraceabilityPredicate[][][] cells;
    private TerminalBuildCursor<TraceabilityPredicate> cursor, census;
    private final int[] order;
    private final BlockPos start, dx, dy, dz;
    private final MultiblockState probe;
    private TerminalBuildCandidates candidates;
    private final TerminalBuildMaterials materials;
    private long lastProgress, waitingSince = -1;
    private BlockPos waitingAt;
    private int attempts;
    private boolean checked, originWasUnloaded;
    private TerminalBuildFaces.Update provisionalFacing, finishingFacing;
    boolean discardResume;
    int placed, missing, blocked;
    String reason;
    BlockPos reasonAt;
    private String accessFailure;
    private BlockPos firstMissing, firstBlocked;
    private boolean limitRejected;

    TerminalBuildJob(AdvancedBlockPattern pattern, int[] order, ServerPlayer player, IMultiController controller,
                     AutoBuildSetting setting, InteractionHand hand, StructureSearchBackoff retries, Direction planFront) {
        this.level = player.serverLevel();
        this.player = player;
        this.controller = controller;
        this.retries = retries;
        this.setting = setting;
        this.hand = hand;
        authorizationStack = player.getItemInHand(hand).copy();
        creative = player.isCreative();
        origin = controller.self().getPos().immutable();
        front = planFront;
        blockFacing = controller.self().getFrontFacing();
        up = controller.self().getUpwardsFacing();
        controllerFlip = controller.self().isFlipped();
        access = (TerminalBuildPatternAccessor) pattern;
        var geometry = (TerminalDismantlePatternAccessor) pattern;
        cells = geometry.enhancedcore$matches();
        this.order = order;
        cursor = new TerminalBuildCursor<>(cells, order, TraceabilityPredicate::isAny);
        census = new TerminalBuildCursor<>(cells, order, TerminalBuildLimits::unrestricted);
        int[] center = geometry.enhancedcore$center();
        int depth = access.enhanced$controllerDepth(order);
        int first = access.enhanced$groups().isGrouped() && depth >= 0 ? depth : center[4];
        boolean flip = setting.isFlipped();
        dx = geometry.enhancedcore$offset(1, 0, 0, front, up, flip);
        dy = geometry.enhancedcore$offset(0, 1, 0, front, up, flip);
        dz = geometry.enhancedcore$offset(0, 0, 1, front, up, flip);
        start = offset(origin, -center[0], -center[1], -first);
        probe = new MultiblockState(level, origin);
        access.enhanced$clear(probe);
        limits = new TerminalBuildLimits(level, origin, access);
        candidates = new TerminalBuildCandidates(probe, setting, limits);
        materials = new TerminalBuildMaterials(access, player, setting);
        lastProgress = level.getGameTime();
    }

    private BlockPos offset(BlockPos from, int x, int y, int z) {
        return from.offset(x * dx.getX() + y * dy.getX() + z * dz.getX(),
                x * dx.getY() + y * dy.getY() + z * dz.getY(),
                x * dx.getZ() + y * dy.getZ() + z * dz.getZ());
    }

    private void observeLimits() {
        if (reason == null && !"unloaded".equals(limits.invalidated())) reason = limits.invalidated();
    }

    boolean done() {
        observeLimits();
        return reason != null || checked && cursor.done() && faces.done();
    }

    private boolean actorValid() {
        if (reason != null) return false;
        if (player.hasDisconnected() || player.isRemoved() || !player.isAlive() || player.level() != level
                || player.isSpectator() || player.isCreative() != creative || !player.mayBuild()) reason = "player";
        return reason == null;
    }

    boolean initialValid() {
        if (!actorValid()) return false;
        var terminal = player.getItemInHand(hand);
        if (!UltimateTerminalBehavior.isUltimateTerminal(terminal) || !ItemStack.matches(terminal, authorizationStack)
                || !terminal.isItemEnabled(level.enabledFeatures())
                || player.getCooldowns().isOnCooldown(terminal.getItem())) reason = "terminal";
        else if (!player.canReach(origin, 1.5)) reason = "distance";
        return reason == null && valid(true);
    }

    // An authorized job owns a detached settings/terminal snapshot, not the player's hotbar.
    // No writes occur while its controller or required chunk is unavailable.
    private boolean prepareTurn() {
        if (!actorValid()) return false;
        if (!loaded(level, origin)) {
            originWasUnloaded = true;
            waitForAccess(origin);
            return false;
        }
        var live = controllerAtOrigin();
        if (live != controller.self()) {
            if (!originWasUnloaded || !(live instanceof IMultiController next)
                    || live.getDefinition() != controller.self().getDefinition()
                    || next.self().getFrontFacing() != blockFacing || next.self().getUpwardsFacing() != up
                    || next.self().isFlipped() != controllerFlip
                    || ((BlockPatternAccessor) next.getPattern()).gtlEnhancedcore$getBlockMatches() != cells
                    || !(next.self() instanceof com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess owner)) {
                reason = "controller";
                return false;
            }
            var nextRetries = owner.enhancedcore$searchBackoff();
            if (!nextRetries.beginTerminalBuild()) { waitForAccess(); return false; }
            retries.endTerminalBuild();
            retries = nextRetries;
            controller = next;
            resetCensus();
        }
        originWasUnloaded = false;
        if ("unloaded".equals(limits.invalidated())) resetCensus();
        // Do not repeatedly interrogate claim/block state (which may issue temporary UNKNOWN
        // tickets) when we already know the next required chunk is unavailable.
        if (waitingAt != null && !ready(waitingAt)) { waitForAccess(waitingAt); return false; }
        waitingAt = null;
        return valid(false);
    }

    private void resetCensus() {
        limits.close();
        limits = new TerminalBuildLimits(level, origin, access);
        cursor = new TerminalBuildCursor<>(cells, order, TraceabilityPredicate::isAny);
        census = new TerminalBuildCursor<>(cells, order, TerminalBuildLimits::unrestricted);
        access.enhanced$clear(probe);
        candidates = new TerminalBuildCandidates(probe, setting, limits);
        checked = false;
        // Recount diagnostics for a new pass; prior actual placements remain counted.
        missing = blocked = 0;
        firstMissing = firstBlocked = null;
    }

    boolean valid(boolean full) {
        observeLimits();
        if (!actorValid()) return false;
        if (!loaded(level, origin)) { originWasUnloaded = true; waitForAccess(origin); return false; }
        if (controllerAtOrigin() != controller.self()
                || controller.self().isInValid() || controller.isFormed() || controller.self().getFrontFacing() != blockFacing
                || controller.self().getUpwardsFacing() != up || controller.self().isFlipped() != controllerFlip) reason = "controller";
        else if (full && ((BlockPatternAccessor) controller.getPattern()).gtlEnhancedcore$getBlockMatches() != cells)
            reason = "controller";
        else if (full && !allowed(origin, false)) {
            if ("unloaded".equals(accessFailure)) { waitForAccess(origin); return false; }
            reason = accessFailure; reasonAt = origin;
        }
        return reason == null;
    }

    private MetaMachine controllerAtOrigin() {
        // Level.getBlockEntity -> MetaMachine.getMachine can request a FULL chunk and refresh
        // UNKNOWN tickets even for a loaded block. Never keep a paused controller chunk alive.
        LevelChunk chunk = level.getChunkSource().getChunkNow(origin.getX() >> 4, origin.getZ() >> 4);
        var be = chunk == null ? null : chunk.getBlockEntity(origin, LevelChunk.EntityCreationType.CHECK);
        return be instanceof IMachineBlockEntity holder ? holder.getMetaMachine() : null;
    }

    static boolean loaded(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos)
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    // Avoid initiating a notification into an immediately adjacent unavailable chunk.
    private boolean ready(BlockPos pos) {
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        return loaded(level, pos) && (x != 0 || loaded(level, pos.west())) && (x != 15 || loaded(level, pos.east()))
                && (z != 0 || loaded(level, pos.north())) && (z != 15 || loaded(level, pos.south()));
    }

    private boolean allowed(BlockPos pos, boolean edit) {
        accessFailure = null;
        if (level.isOutsideBuildHeight(pos)) accessFailure = "height";
        else if (!loaded(level, pos)) accessFailure = "unloaded";
        else if (!level.getWorldBorder().isWithinBounds(pos)) accessFailure = "border";
        else if (!level.mayInteract(player, pos) || edit && !player.mayUseItemAt(pos, Direction.UP, authorizationStack))
            accessFailure = "permission";
        else if (CLAIMS) {
            var api = FTBChunksAPI.api();
            if (!api.isManagerLoaded()) accessFailure = "protection_unavailable";
            else if (api.getManager().shouldPreventInteraction(player, hand, pos,
                    edit ? Protection.EDIT_BLOCK : Protection.INTERACT_BLOCK, null)) accessFailure = "claim";
        }
        return accessFailure == null;
    }

    int turn(long deadline, int limit) {
        int initial = attempts;
        if (!prepareTurn()) { progress(); return 0; }
        var lock = controller.getPatternLock();
        if (!lock.tryLock()) {
            if (valid(false)) {
                waitForAccess();
                progress();
            }
            return 0;
        }
        try {
            if (!valid(true)) return 0;
            while (!done() && attempts - initial < limit && System.nanoTime() - deadline < 0) {
                if (!checked) {
                    if (!censusStep()) break;
                    continue;
                }
                if (cursor.done()) {
                    if (!finishFacing()) break;
                    continue;
                }
                var predicate = cursor.seek();
                if (predicate == null) continue;
                BlockPos pos = offset(start, cursor.x(), cursor.y(), cursor.z());
                if (level.isOutsideBuildHeight(pos)) {
                    reason = "height";
                    break;
                }
                if (!ready(pos)) {
                    waitForAccess(pos);
                    break; // resume at this cell, never request a chunk ticket
                }
                waitingSince = -1;
                build(pos, predicate);
                if (waitingSince >= 0 || "unloaded".equals(limits.invalidated())) break;
                cursor.advance();
            }
            progress();
        } finally {
            lock.unlock();
        }
        return attempts - initial;
    }

    private boolean censusStep() {
        if (census.done()) {
            candidates.afterCensus();
            checked = true;
            waitingSince = -1;
            return true;
        }
        var trace = census.seek();
        if (trace == null) return true;
        BlockPos pos = offset(start, census.x(), census.y(), census.z());
        if (level.isOutsideBuildHeight(pos)) { reason = "height"; return false; }
        if (!ready(pos)) { waitForAccess(pos); return false; }
        waitingSince = -1;
        if (!limits.record(pos, census.z(), trace)) return false;
        census.advance();
        return true;
    }

    private void progress() {
        if (done() || level.getGameTime() - lastProgress < (waitingSince >= 0 ? 200 : 40)) return;
        lastProgress = level.getGameTime();
        if (waitingSince >= 0) TerminalBuildTasks.message(player, "waiting", placed);
        else if (!checked) TerminalBuildTasks.message(player, "checking", census.visited() * 100 / census.volume());
        else if (cursor.done()) TerminalBuildTasks.message(player, "orienting", placed);
        else TerminalBuildTasks.message(player, "progress", placed, cursor.visited() * 100 / cursor.volume());
    }

    private void waitForAccess(BlockPos pos) {
        waitingAt = pos.immutable();
        waitForAccess();
    }

    private void waitForAccess() {
        long now = level.getGameTime();
        if (waitingSince < 0) waitingSince = now;
        // Keep the authorization queued while required chunks unload; never force-load them.
    }

    private void build(BlockPos pos, TraceabilityPredicate predicate) {
        access.enhanced$update(probe, pos, predicate);
        BlockState existing = level.getBlockState(pos);
        if (!existing.isAir()) {
            boolean accepted = false;
            for (var rule : predicate.common) if (rule.predicate.test(probe)) { accepted = true; break; }
            if (!accepted) for (var rule : predicate.limited) if (rule.predicate.test(probe)) { accepted = true; break; }
            for (var rule : predicate.limited) rule.testLimited(probe);
            // Never replace a foreign block. Distinguish a wrong occupied cell from an already valid cell.
            if (!accepted) recordBlocked(pos);
            return;
        }
        var options = candidates.select(predicate, cursor.z());
        var itemOptions = setting.apply(options);
        var choice = materials.find(itemOptions);
        if (choice == null) {
            if (!itemOptions.isEmpty()) { missing++; if (firstMissing == null) firstMissing = pos.immutable(); }
            return;
        }
        if (!loaded(level, pos)) { waitForAccess(pos); return; }
        if (!level.isEmptyBlock(pos)) return;

        BlockState specified = null;
        Result result;
        if (choice.fluid() != null) {
            var state = choice.fluid().defaultFluidState().createLegacyBlock();
            if (state.isAir()) return;
            result = commit(pos, state, () -> level.isEmptyBlock(pos) && level.setBlock(pos, state, 3), choice.pay(), false);
        } else if (choice.stack().getItem() instanceof BlockItem block) {
            for (var option : options) {
                if (!option.getItemStackForm().is(choice.stack().getItem())) continue;
                if (TerminalBuildPatternAccessor.enhanced$exact(option)) specified = option.getBlockState();
                break;
            }
            var hit = BlockHitResult.miss(player.getPosition(0), Direction.UP, pos);
            var context = new BlockPlaceContext(level, player, hand, choice.stack().copy(), hit);
            // BlockItem.place handles replaceability, collisions, BE data, placedBy, sound and game events.
            if (!context.getClickedPos().equals(pos)) { recordBlocked(pos); return; }
            var exact = specified;
            result = commit(pos, block.getBlock().defaultBlockState(), () -> {
                if (!level.isEmptyBlock(pos) || !block.place(context).consumesAction()) return false;
                var live = level.getBlockState(pos);
                if (live.getBlock() != block.getBlock()) return false;
                // Exact states are already determinate. Plain directional blocks use the
                // available native geometry now, then refine once all neighbors are present.
                var initial = exact != null && exact.getBlock() == live.getBlock()
                        ? DirectionalBlockStates.toActualState(exact, front) : orient(pos, live);
                return initial == live || level.setBlock(pos, initial, 3);
            }, choice.pay(), exact == null);
        } else { recordBlocked(pos); return; }

        if (result == Result.PLACED || result == Result.PLACED_WITH_WARNING) {
            placed++;
            if (provisionalFacing != null && faces.owns(provisionalFacing, level)) faces.add(provisionalFacing);
            provisionalFacing = null;
        } else if (result == Result.INSUFFICIENT && reason == null && !limitRejected) {
            missing++; if (firstMissing == null) firstMissing = pos.immutable();
        } else if (reason == null && !"unloaded".equals(limits.invalidated())) recordBlocked(pos);
    }

    private void recordBlocked(BlockPos pos) {
        blocked++;
        if (firstBlocked == null) firstBlocked = pos.immutable();
    }

    String partialDetail() {
        return (firstMissing == null ? "" : " [" + firstMissing.toShortString() + "]")
                + (firstBlocked == null ? "" : " [" + firstBlocked.toShortString() + "]");
    }

    private static int component(BlockPos delta, BlockPos axis) {
        return delta.getX() * axis.getX() + delta.getY() * axis.getY() + delta.getZ() * axis.getZ();
    }

    private boolean includes(BlockPos pos) {
        if (origin.equals(pos)) return true;
        var delta = pos.subtract(start);
        int x = component(delta, dx), y = component(delta, dy), z = component(delta, dz);
        return z >= 0 && z < order.length && y >= 0 && y < cells[0].length && x >= 0 && x < cells[0][0].length
                && !cells[order[z]][y][x].isAny();
    }

    private BlockState orient(BlockPos pos, BlockState state) {
        if (!TerminalBuildFaces.directional(state)) return state;
        var be = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        MetaMachine machine = be instanceof IMachineBlockEntity holder ? holder.getMetaMachine() : null;
        if (machine instanceof IMultiController) return state;
        return TerminalBuildFaces.target(access, pos, state, front, (from, side) -> {
            var neighbor = from.relative(side);
            if (machine != null && !machine.isFacingValid(side)) return false;
            if (!includes(neighbor)) return true;
            if (!loaded(level, neighbor)) return false;
            var adjacent = level.getBlockState(neighbor);
            return machine == null ? adjacent.is(Blocks.AIR) : adjacent.isAir();
        });
    }

    private Result commit(BlockPos pos, BlockState expected, BooleanSupplier place, BooleanSupplier pay,
                          boolean keepFacing) {
        attempts++;
        provisionalFacing = null;
        accessFailure = null;
        limitRejected = false;
        limits.begin();
        boolean success = false;
        try {
            var result = BlockReplacementTransaction.place(level, player, pos, expected, place, target -> {
                if (!allowed(target, true)) return false;
                if (!target.equals(pos) && !ready(target)) { accessFailure = "unloaded"; return false; }
                limits.touch(target);
                return true;
            }, () -> {
                if (!valid(false) || !ready(pos)) return false;
                if (!limits.confirm(this::ready)) { limitRejected = true; return false; }
                if (!valid(false)) return false;
                if (keepFacing) provisionalFacing = TerminalBuildFaces.takeOwnership(level, pos, level.getBlockState(pos));
                if (!pay.getAsBoolean()) return false;
                limits.paying();
                return true;
            }, (failure, target) -> {
                if (reason != null) return;
                switch (failure) {
                    case ACCESS -> {
                        if ("unloaded".equals(accessFailure)) { waitForAccess(target); return; }
                        reason = accessFailure == null ? "permission" : accessFailure;
                    }
                    case EVENT_CANCELED -> reason = "event_rejected";
                    case EDITED, BLOCK_CHANGED -> reason = "changed";
                    case SNAPSHOT, UNAVAILABLE -> reason = "transaction";
                    // Ordinary placement rejection (e.g. collision) and missing material are counted, not permissions.
                    default -> { return; }
                }
                reasonAt = target;
            });
            success = result == Result.PLACED || result == Result.PLACED_WITH_WARNING;
            observeLimits();
            return result;
        } finally {
            limits.finish(success);
            if (!success) provisionalFacing = null;
        }
    }

    void changed(BlockPos pos, BlockState state, boolean tickFlagOnly) {
        if (tickFlagOnly && limits.unchangedTickMask(pos, state)) return;
        long key = pos.asLong();
        limits.changed(key, state);
        faces.changed(key);
        if (provisionalFacing != null && provisionalFacing.pos().equals(pos) && provisionalFacing.before() != state)
            provisionalFacing = null;
        if (finishingFacing != null && finishingFacing.pos().equals(pos) && finishingFacing.before() != state)
            finishingFacing = null;
    }

    void chunkUnloaded(long key, int chunkX, int chunkZ) {
        limits.chunkUnloaded(key);
        if (chunkX == (origin.getX() >> 4) && chunkZ == (origin.getZ() >> 4)) originWasUnloaded = true;
        // The rotation is orthonormal, so extrema of the configured box suffice.
        var far = offset(start, cells[0][0].length - 1, cells[0].length - 1, order.length - 1);
        if (chunkX >= (Math.min(start.getX(), far.getX()) >> 4) && chunkX <= (Math.max(start.getX(), far.getX()) >> 4)
                && chunkZ >= (Math.min(start.getZ(), far.getZ()) >> 4) && chunkZ <= (Math.max(start.getZ(), far.getZ()) >> 4))
            faces.chunkUnloaded(key);
    }

    TerminalBuildResume checkpoint() {
        if (discardResume || faces.done()) return null;
        return new TerminalBuildResume(level, origin, player.getUUID(), controller, cells, order,
                front, up, controllerFlip, setting.isFlipped(), faces);
    }

    void restore(TerminalBuildResume saved) {
        if (saved.matches(level, origin, player.getUUID(), controller, cells, order, front, up, controllerFlip, setting.isFlipped()))
            saved.transfer(level, faces);
    }

    private boolean finishFacing() {
        var change = faces.peek();
        BlockPos pos = change.pos();
        if (faces.lostChunk(change)) { faces.advance(); return true; }
        if (!ready(pos)) { waitForAccess(pos); return false; }
        waitingSince = -1;
        faces.advance();
        if (!faces.owns(change, level)) return true;
        var current = level.getBlockState(pos);
        var target = orient(pos, current);
        if (target != current) {
            finishingFacing = change;
            try {
                var result = commit(pos, target,
                        () -> change.current(level) && level.getBlockState(pos) == current && level.setBlock(pos, target, 3),
                        () -> true, false);
                if (result == Result.CANCELED && finishingFacing != null && faces.owns(change, level)) faces.add(change);
            } finally {
                finishingFacing = null;
            }
        }
        return true;
    }
}

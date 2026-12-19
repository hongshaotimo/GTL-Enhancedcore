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
    final IMultiController controller;
    final StructureSearchBackoff retries;
    final BlockPos origin;
    final TerminalBuildFaces faces = new TerminalBuildFaces();
    final TerminalBuildLimits limits;
    private final TerminalBuildPatternAccessor access;
    private final AutoBuildSetting setting;
    private final InteractionHand hand;
    private final ItemStack terminal, original;
    private final boolean creative, controllerFlip;
    private final Direction front, up;
    private final TraceabilityPredicate[][][] cells;
    private final TerminalBuildCursor<TraceabilityPredicate> cursor, census;
    private final int[] order;
    private final BlockPos start, dx, dy, dz;
    private final MultiblockState probe;
    private final TerminalBuildCandidates candidates;
    private final TerminalBuildMaterials materials;
    private long lastProgress, waitingSince = -1;
    private int attempts;
    private boolean checked;
    private TerminalBuildFaces.Update provisionalFacing, finishingFacing;
    boolean discardResume;
    int placed;
    String reason;

    TerminalBuildJob(AdvancedBlockPattern pattern, int[] order, ServerPlayer player, IMultiController controller,
                     AutoBuildSetting setting, InteractionHand hand, StructureSearchBackoff retries) {
        this.level = player.serverLevel();
        this.player = player;
        this.controller = controller;
        this.retries = retries;
        this.setting = setting;
        this.hand = hand;
        terminal = player.getItemInHand(hand);
        original = terminal.copy();
        creative = player.isCreative();
        origin = controller.self().getPos().immutable();
        front = controller.self().getFrontFacing();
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

    boolean done() {
        if (reason == null) reason = limits.invalidated();
        return reason != null || checked && cursor.done() && faces.done();
    }

    boolean valid(boolean full) {
        if (reason == null) reason = limits.invalidated();
        if (reason != null) return false;
        if (player.hasDisconnected() || player.isRemoved() || !player.isAlive() || player.level() != level
                || player.isSpectator() || player.isCreative() != creative || !player.mayBuild()) reason = "player";
        else if (player.getItemInHand(hand) != terminal || !ItemStack.matches(terminal, original)
                || !terminal.isItemEnabled(level.enabledFeatures())
                || full && (!UltimateTerminalBehavior.isUltimateTerminal(terminal)
                || player.getCooldowns().isOnCooldown(terminal.getItem()))) reason = "terminal";
        else if (!player.canReach(origin, 1.5)) reason = "distance";
        else if (!loaded(level, origin) || MetaMachine.getMachine(level, origin) != controller.self()
                || controller.self().isInValid() || controller.isFormed() || controller.self().getFrontFacing() != front
                || controller.self().getUpwardsFacing() != up || controller.self().isFlipped() != controllerFlip) reason = "controller";
        else if (full && ((BlockPatternAccessor) controller.getPattern()).gtlEnhancedcore$getBlockMatches() != cells)
            reason = "controller";
        else if (full && !allowed(origin, false)) reason = "protected";
        return reason == null;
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
        if (!loaded(level, pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player, pos)
                || edit && !player.mayUseItemAt(pos, Direction.UP, terminal)) return false;
        if (!CLAIMS) return true;
        var api = FTBChunksAPI.api();
        return api.isManagerLoaded() && !api.getManager().shouldPreventInteraction(player, hand, pos,
                edit ? Protection.EDIT_BLOCK : Protection.INTERACT_BLOCK, null);
    }

    int turn(long deadline, int limit) {
        int initial = attempts;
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
                    waitForAccess();
                    break; // resume at this cell, never request a chunk ticket
                }
                waitingSince = -1;
                build(pos, predicate);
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
        if (!ready(pos)) { waitForAccess(); return false; }
        waitingSince = -1;
        if (!limits.record(pos, census.z(), trace)) return false;
        census.advance();
        return true;
    }

    private void progress() {
        if (done() || level.getGameTime() - lastProgress < 40) return;
        lastProgress = level.getGameTime();
        if (waitingSince >= 0) TerminalBuildTasks.message(player, "waiting", placed);
        else if (!checked) TerminalBuildTasks.message(player, "checking", census.visited() * 100 / census.volume());
        else if (cursor.done()) TerminalBuildTasks.message(player, "orienting", placed);
        else TerminalBuildTasks.message(player, "progress", placed, cursor.visited() * 100 / cursor.volume());
    }

    private void waitForAccess() {
        long now = level.getGameTime();
        if (waitingSince < 0) waitingSince = now;
        if (now - waitingSince >= 200) reason = "unloaded";
    }

    private void build(BlockPos pos, TraceabilityPredicate predicate) {
        access.enhanced$update(probe, pos, predicate);
        BlockState existing = level.getBlockState(pos);
        if (!existing.isAir()) {
            for (var rule : predicate.limited) rule.testLimited(probe);
            return;
        }
        var options = candidates.select(predicate, cursor.z());
        var choice = materials.find(setting.apply(options));
        if (choice == null) return;
        if (!loaded(level, pos)) { reason = "unloaded"; return; }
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
            if (!context.getClickedPos().equals(pos)) return;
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
        } else return;

        if (result == Result.PLACED || result == Result.PLACED_WITH_WARNING) {
            placed++;
            if (provisionalFacing != null && faces.owns(provisionalFacing, level)) faces.add(provisionalFacing);
            provisionalFacing = null;
        }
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
        limits.begin();
        boolean success = false;
        try {
            var result = BlockReplacementTransaction.place(level, player, pos, expected, place, target -> {
                if (!allowed(target, true) || !target.equals(pos) && !ready(target)) return false;
                limits.touch(target);
                return true;
            }, () -> {
                if (!valid(false) || !ready(pos) || !limits.confirm(this::ready) || !valid(false)) return false;
                if (keepFacing) provisionalFacing = TerminalBuildFaces.takeOwnership(level, pos, level.getBlockState(pos));
                if (!pay.getAsBoolean()) return false;
                limits.paying();
                return true;
            });
            success = result == Result.PLACED || result == Result.PLACED_WITH_WARNING;
            if (result == Result.CANCELED && reason == null)
                reason = limits.invalidated() != null ? limits.invalidated() : "protected";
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
        if (!ready(pos)) { waitForAccess(); return false; }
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

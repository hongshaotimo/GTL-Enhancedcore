package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess;
import com.gtl.enhancedcore.mixin.gtlcore.TerminalDismantlePatternAccessor;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

/** Player-initiated builds only. Each server tick shares a single deadline and placement cap. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class TerminalBuildTasks {
    private static final int MIN_VOLUME = 16_384, MAX_JOBS = 8, MAX_WRITES = 1024, MAX_RESUMES = 8;
    private static final long BUDGET_NANOS = 8_000_000L;
    private static final ArrayDeque<TerminalBuildJob> JOBS = new ArrayDeque<>();
    private static final ArrayDeque<TerminalBuildResume> RESUMES = new ArrayDeque<>();
    private static TerminalBuildJob active;
    private static volatile boolean tracking;

    private TerminalBuildTasks() {}

    public static boolean tracking() { return tracking; }

    public static void changed(ServerLevel level, BlockPos pos, BlockState state) {
        changed(level, pos, null, state);
    }

    public static void changed(ServerLevel level, BlockPos pos, BlockState previous, BlockState state) {
        if (!level.getServer().isSameThread()) {
            var immutable = pos.immutable();
            level.getServer().execute(() -> changed(level, immutable, state));
            return;
        }
        boolean tickFlagOnly = TerminalBuildFaces.tickFlagOnly(previous, state) && level.getBlockState(pos) == state;
        if (active != null && active.level == level) active.changed(pos, state, tickFlagOnly);
        if (!JOBS.isEmpty()) for (var job : JOBS) if (job.level == level) job.changed(pos, state, tickFlagOnly);
        if (!tickFlagOnly && !RESUMES.isEmpty() && RESUMES.removeIf(saved -> saved.changed(level, pos))) updateTracking();
    }

    private static void updateTracking() { tracking = active != null || !JOBS.isEmpty() || !RESUMES.isEmpty(); }

    private static void recover(TerminalBuildJob job) {
        for (var entries = RESUMES.iterator(); entries.hasNext();) {
            var saved = entries.next();
            if (!saved.sameTarget(job.level, job.origin)) continue;
            entries.remove();
            job.restore(saved);
            break;
        }
    }

    private static void retain(TerminalBuildJob job) {
        if (job.reason == null || job.reason.equals("controller") || job.reason.equals("error")) return;
        var saved = job.checkpoint();
        if (saved == null || saved.expired()) return;
        if (RESUMES.size() >= MAX_RESUMES) RESUMES.removeFirst();
        RESUMES.addLast(saved);
    }

    public static boolean busy(Player player, IMultiController controller) {
        if (!tracking || !(player instanceof ServerPlayer server) || !server.serverLevel().getServer().isSameThread()) return false;
        if (active != null && (active.player == player || active.controller == controller)) return true;
        for (var job : JOBS) if (job.player == player || job.controller == controller) return true;
        return false;
    }

    public static boolean rejectRepeat(UseOnContext context) {
        if (!tracking || !(context.getPlayer() instanceof ServerPlayer player) || !player.isShiftKeyDown()
                || !(context.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !TerminalBuildJob.loaded(level, context.getClickedPos())) return false;
        if (MetaMachine.getMachine(level, context.getClickedPos()) instanceof IMultiController target && busy(player, target)) {
            TerminalBuildJob owned = active != null && active.player == player
                    && active.level == level && active.origin.equals(context.getClickedPos()) ? active : null;
            if (owned == null) for (var job : JOBS)
                if (job.player == player && job.level == level && job.origin.equals(context.getClickedPos())) { owned = job; break; }
            if (owned != null) { owned.reason = "cancelled"; message(player, "cancel_requested"); }
            else message(player, "busy");
            return true;
        }
        return false;
    }

    /** False means the untouched native operation still owns the click. */
    public static boolean trySubmit(AdvancedBlockPattern pattern, Player actor, MultiblockState state,
                                    AutoBuildSetting setting, UseOnContext context) {
        if (!(actor instanceof ServerPlayer player) || player instanceof FakePlayer
                || !(state.world instanceof ServerLevel level) || !level.getServer().isSameThread()
                || player.level() != level || context.getLevel() != level || !state.controllerPos.equals(context.getClickedPos())
                || !UltimateTerminalBehavior.isUltimateTerminal(player.getItemInHand(context.getHand()))
                || setting.isDismantleMode() || setting.isReplaceMode()) return false;
        if (!TerminalBuildJob.loaded(level, state.controllerPos)) {
            message(player, "stopped", 0, Component.translatable("gtl_enhancedcore.terminal.build.reason.unloaded"));
            return true;
        }
        var controller = state.getController();
        if (controller == null || controller.isFormed() || controller.self() instanceof IStructureTierMachine
                || !(controller.self() instanceof StructureSearchAccess owner)) return false;
        if (busy(player, controller) || TerminalDismantleTasks.busy(player, controller)) {
            message(player, "busy");
            return true;
        }
        var cells = ((TerminalDismantlePatternAccessor) pattern).enhancedcore$matches();
        var layout = (TerminalBuildPatternAccessor) pattern;
        int[] repetitions = layout.enhanced$repetitions(setting.getRepeatCount());
        int[] order = layout.enhanced$groups().sliceOrder(repetitions);
        if ((long) order.length * cells[0].length * cells[0][0].length < MIN_VOLUME) return false;
        if (JOBS.size() + (active == null ? 0 : 1) >= MAX_JOBS) {
            message(player, "full");
            return true;
        }
        var retries = owner.enhancedcore$searchBackoff();
        var planFront = com.gtl.enhancedcore.common.structure.Syphon1Site.terminalFacing(controller.self(), setting.isFlipped());
        if (planFront == null) {
            message(player, "stopped", 0, Component.translatable("gtl_enhancedcore.terminal.build.reason.qs1_orientation"));
            return true;
        }
        var job = new TerminalBuildJob(pattern, order, player, controller, setting, context.getHand(), retries, planFront);
        if (!job.initialValid()) {
            job.limits.close();
            report(job);
            return true;
        }
        if (!retries.beginTerminalBuild()) {
            job.limits.close();
            message(player, "busy");
            return true;
        }
        boolean queued = false;
        try {
            recover(job);
            JOBS.addLast(job);
            tracking = queued = true;
        } finally {
            if (!queued) {
                try {
                    retries.endTerminalBuild();
                } finally {
                    job.limits.close();
                }
            }
        }
        message(player, "started");
        return true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !tracking) return;
        if (!RESUMES.isEmpty()) RESUMES.removeIf(TerminalBuildResume::expired);
        if (JOBS.isEmpty()) { updateTracking(); return; }
        long end = System.nanoTime() + BUDGET_NANOS;
        int left = MAX_WRITES;
        // Unspent time and write quota pass to the next player. If one callback overruns,
        // the first player who missed a turn remains at the front for the following tick.
        for (int turns = JOBS.size(); turns > 0 && left > 0 && !JOBS.isEmpty(); turns--) {
            long now = System.nanoTime();
            if (now - end >= 0) break;
            var job = JOBS.removeFirst();
            active = job;
            boolean keep = false;
            try {
                left -= job.turn(now + (end - now) / turns, (left + turns - 1) / turns);
                keep = !job.done();
            } catch (RuntimeException failure) {
                job.reason = "error";
                GTLEnhancedcore.LOGGER.error("Terminal build stopped at {} after {} placements", job.origin, job.placed, failure);
            } finally {
                active = null;
                if (keep) JOBS.addLast(job);
                else {
                    try {
                        job.retries.endTerminalBuild();
                        retain(job);
                    } finally {
                        job.limits.close();
                    }
                }
                updateTracking();
            }
            if (!keep) report(job);
        }
    }

    @SubscribeEvent
    public static void unloadChunk(ChunkEvent.Unload event) {
        if (!tracking || !(event.getLevel() instanceof ServerLevel level)) return;
        var pos = event.getChunk().getPos();
        if (level.getServer().isSameThread()) invalidateChunk(level, pos.toLong(), pos.x, pos.z);
        else level.getServer().execute(() -> invalidateChunk(level, pos.toLong(), pos.x, pos.z));
    }

    private static void invalidateChunk(ServerLevel level, long key, int x, int z) {
        if (active != null && active.level == level) active.chunkUnloaded(key, x, z);
        for (var job : JOBS) if (job.level == level) job.chunkUnloaded(key, x, z);
        RESUMES.removeIf(saved -> saved.unloaded(level, key));
        updateTracking();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (level.getServer().isSameThread()) release(level);
        else level.getServer().execute(() -> release(level));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { release(null); }

    private static void release(ServerLevel level) {
        if (active != null && (level == null || active.level == level)) {
            active.discardResume = true;
            active.reason = "unloaded";
        }
        JOBS.removeIf(job -> {
            if (level != null && job.level != level) return false;
            try {
                job.retries.endTerminalBuild();
            } finally {
                job.limits.close();
            }
            return true;
        });
        RESUMES.removeIf(saved -> level == null || saved.sameWorld(level));
        updateTracking();
    }

    private static void report(TerminalBuildJob job) {
        if (job.player.hasDisconnected()) return;
        if (job.reason == null && (job.missing > 0 || job.blocked > 0))
            message(job.player, "partial", job.placed, job.missing, job.blocked, job.partialDetail());
        else if (job.reason == null) message(job.player, "done", job.placed);
        else message(job.player, "stopped", job.placed,
                Component.translatable("gtl_enhancedcore.terminal.build.reason." + job.reason)
                        .append(job.reasonAt == null ? "" : " [" + job.reasonAt.toShortString() + "]"));
    }

    static void message(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("gtl_enhancedcore.terminal.build." + key, args), true);
    }
}

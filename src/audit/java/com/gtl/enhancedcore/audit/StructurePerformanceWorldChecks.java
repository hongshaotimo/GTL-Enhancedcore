package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchAccess;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchBackoff;
import com.gtl.enhancedcore.common.performance.structure.StructureWorldAccess;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.TickTask;
import org.gtlcore.gtlcore.api.pattern.PatternRetryController;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Cross-tick fixture for a freshly created isolated world. No event subscriber or world launcher. */
public final class StructurePerformanceWorldChecks {
    private final ServerLevel level;
    private final List<String> checks;
    // Span a chunk boundary inside both the simulation radius and the view radius at distance four.
    private final BlockPos origin = new BlockPos(16, 100, 16);
    private final Map<BlockPos, BlockState> layout = new LinkedHashMap<>();
    private MultiblockControllerMachine machine;
    private StructureSearchBackoff budget;
    private BlockPos shell;
    private BlockState shellState;
    private int stage, repairs;
    private final CompletableFuture<Void> nestedRepair = new CompletableFuture<>();
    private long deadline;
    private boolean closed;

    public StructurePerformanceWorldChecks(ServerLevel level, List<String> checks) throws Exception {
        this.level = level;
        this.checks = checks;
        StructurePerformanceChecks.runWorld(level, checks);
        var definition = GTRegistries.MACHINES.get(new ResourceLocation("gtceu", "coke_oven"));
        if (!level.isEmptyBlock(origin)) throw new IllegalStateException("isolated fixture must be empty");
        level.setBlockAndUpdate(origin, definition.defaultBlockState());
        machine = (MultiblockControllerMachine) MetaMachine.getMachine(level, origin);
        machine.setFrontFacing(Direction.NORTH);
        budget = ((StructureSearchAccess) machine).enhancedcore$searchBackoff();
        var pattern = machine.getPattern();
        var accessor = (BlockPatternAccessor) pattern;
        var cells = accessor.gtlEnhancedcore$getBlockMatches();
        int[] center = accessor.enhanced$getCenterOffset();
        for (int z = 0; z < cells.length; z++) for (int y = 0; y < cells[z].length; y++) {
            for (int x = 0; x < cells[z][y].length; x++) {
                var predicate = cells[z][y][x];
                if (predicate.isController) continue;
                BlockPos pos = accessor.enhanced$chamberOffset(x - center[0], y - center[1], z - center[2],
                        machine.getFrontFacing(), machine.getUpwardsFacing(), false).offset(origin);
                BlockState state = candidate(predicate);
                if (!level.isEmptyBlock(pos)) throw new IllegalStateException("fixture intersects existing block " + pos);
                layout.put(pos, state);
                if (!state.isAir() && !state.hasBlockEntity() && shell == null) { shell = pos; shellState = state; }
            }
        }
        if (shell == null) throw new AssertionError("coke oven has no shell fixture");
        for (var entry : layout.entrySet()) if (!entry.getKey().equals(shell)) level.setBlockAndUpdate(entry.getKey(), entry.getValue());
        deadline = level.getGameTime() + 1200;
    }

    /** Called once per server END tick; returns true after all checks and cleanup completed. */
    public boolean tick() throws Exception {
        if (closed) return true;
        if (!level.getServer().isSameThread()) throw new IllegalStateException("server thread required");
        if (!level.isLoaded(origin) || MetaMachine.getMachine(level, origin) != machine)
            throw new AssertionError("fixture unloaded or replaced at " + origin + " during stage " + stage);
        if (level.getGameTime() > deadline) {
            var field = MultiblockWorldSavedData.class.getDeclaredField("controllers");
            field.setAccessible(true);
            var controllers = (java.util.Collection<?>) field.get(MultiblockWorldSavedData.getOrCreate(level));
            throw new AssertionError("structure lifecycle timed out at stage " + stage + ", repairs=" + repairs
                    + ", registered=" + controllers.contains(machine) + ", failures=" + budget.failures()
                    + ", needsFormation=" + budget.requiresFormation() + ", error=" + machine.getMultiblockState().hasError());
        }
        switch (stage) {
            case 0 -> {
                if (budget.failures() == 0) return false;
                check(!machine.isFormed(), "structure_incomplete_real_async_search_fails");
                level.setBlockAndUpdate(shell, shellState);
                check(budget.failures() == 0, "structure_shell_repair_wakes_before_backoff_deadline");
                stage++;
            }
            case 1 -> {
                if (!machine.isFormed()) return false;
                check(!machine.getMultiblockState().hasError(), "structure_async_success_confirms_on_server_and_forms");
                // A server task can commit formation and receive another block event before
                // the event loop drains any work submitted with execute() from inside that task.
                var saved = MultiblockWorldSavedData.getOrCreate(level);
                saved.addAsyncLogic(machine);
                var server = level.getServer();
                server.tell(new TickTask(server.getTickCount(), () -> {
                    try {
                        var retry = ((PatternRetryController) machine).gtlcore$getPatternRetryState();
                        check(retry.isActive(), "structure_has_retry_listener_before_commit");
                        saved.removeAsyncLogic(machine);
                        boolean detached = !retry.isActive();
                        level.removeBlock(shell, false);
                        // Level may defer the notification when already inside a TickTask. Deliver it
                        // at this exact boundary to reproduce a notification preceding index cleanup.
                        if (machine.isFormed()) ((PatternRetryController) machine).gtlcore$onStructureBlockChanged(false);
                        check(!machine.isFormed(), "structure_shell_break_immediately_invalidates");
                        var field = MultiblockWorldSavedData.class.getDeclaredField("controllers");
                        field.setAccessible(true);
                        boolean registered = ((java.util.Collection<?>) field.get(saved)).contains(machine);
                        if (!detached || !registered || !retry.isActive()) throw new AssertionError(
                                "same-task repair: detached=" + detached + ", registered=" + registered
                                        + ", retryActive=" + retry.isActive());
                        checks.add("structure_same_task_removal_and_break_reregisters");
                        level.setBlockAndUpdate(shell, shellState);
                        nestedRepair.complete(null);
                    } catch (Throwable failure) { nestedRepair.completeExceptionally(failure); }
                }));
                stage++;
            }
            case 2 -> {
                if (!nestedRepair.isDone()) return false;
                nestedRepair.join();
                if (!machine.isFormed()) return false;
                if (machine.getMultiblockState().hasError()) throw new AssertionError("repair failed at " + repairs);
                if (++repairs < 6) {
                    level.removeBlock(shell, false);
                    if (machine.isFormed()) throw new AssertionError("still formed on break " + repairs);
                    level.setBlockAndUpdate(shell, shellState);
                    return false;
                }
                checks.add("structure_repair_reforms_after_real_event");
                checks.add("structure_six_consecutive_break_repair_cycles");
                machine.onPartUnload();
                check(machine.getMultiblockState().hasError(), "structure_part_unload_immediately_marks_unavailable");
                stage++;
            }
            case 3 -> {
                if (machine.getMultiblockState().hasError()) return false;
                check(machine.isFormed(), "structure_part_unload_recovers_from_fresh_server_confirmation");
                machine.onRotated(Direction.NORTH, Direction.SOUTH);
                check(!machine.isFormed(), "structure_rotation_immediately_invalidates_real_formed_machine");
                stage++;
            }
            case 4 -> {
                if (!machine.isFormed()) return false;
                check(!machine.getMultiblockState().hasError(), "structure_rotation_reschedules_without_periodic_formed_scans");
                // Reserve a successful attempt then invalidate it before any queued continuation.
                long token = budget.begin(System.nanoTime());
                check(token >= 0 && budget.queue(token), "structure_fixture_reserves_one_pending_completion");
                machine.onPartUnload();
                check(!budget.current(token), "structure_part_unload_rejects_pending_old_generation");
                budget.completed();
                stage++;
            }
            case 5 -> {
                if (machine.getMultiblockState().hasError()) return false;
                machine.onUnload();
                check(budget.begin(Long.MAX_VALUE) == -1, "structure_real_unload_rejects_pending_search");
                var watches = ((StructureWorldAccess) MultiblockWorldSavedData.getOrCreate(level)).enhancedcore$searchWatches();
                check(watches.searchCount() == 0, "structure_real_unload_releases_watches");
                close();
                return true;
            }
            default -> throw new AssertionError(stage);
        }
        return false;
    }

    /** Duplicate the verified fixture in the disposable world, leaving one shell out of alternating builds. */
    public int loadGrid() {
        if (!closed || !level.getServer().isSameThread()) throw new IllegalStateException("after lifecycle on server only");
        var definition = GTRegistries.MACHINES.get(new ResourceLocation("gtceu", "coke_oven"));
        int controllers = 0;
        for (int i = 0; i < 12; i++) for (int k = 0; k < 8; k++) {
            var at = new BlockPos(-22 + 4 * i, 96, -4 + 4 * k);
            var shift = at.subtract(origin);
            for (var cell : layout.entrySet()) {
                if ((i + k) % 2 != 0 && cell.getKey().equals(shell)) continue;
                if (!cell.getValue().isAir()) level.setBlockAndUpdate(cell.getKey().offset(shift), cell.getValue());
            }
            level.setBlockAndUpdate(at, definition.defaultBlockState());
            var controller = (MultiblockControllerMachine) MetaMachine.getMachine(level, at);
            controller.setFrontFacing(Direction.NORTH);
            controllers++;
        }
        return controllers;
    }

    public void close() {
        if (closed) return;
        closed = true;
        if (machine != null) machine.onUnload();
        level.removeBlock(origin, false);
        for (BlockPos pos : layout.keySet()) level.removeBlock(pos, false);
    }

    private static BlockState candidate(TraceabilityPredicate predicate) {
        if (predicate.isAny() || predicate.isAir()) return Blocks.AIR.defaultBlockState();
        for (var simple : predicate.common) if (simple.candidates != null) {
            var candidates = simple.candidates.get();
            if (candidates != null && candidates.length != 0) return candidates[0].getBlockState();
        }
        for (var simple : predicate.limited) if (simple.candidates != null) {
            var candidates = simple.candidates.get();
            if (candidates != null && candidates.length != 0) return candidates[0].getBlockState();
        }
        throw new AssertionError("coke oven predicate has no fixture candidate");
    }

    private void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks.add(label);
    }
}

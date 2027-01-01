// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.performance.structure;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.performance.structure.StructureSearchWatches.Bounds;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.mixin.gtceu.StructureSearchFormationInvoker;
import java.util.concurrent.locks.Lock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;

public final class StructureSearchScheduler {
    private static final ThreadLocal<StructureSearchScheduler.Attempt> ATTEMPT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> CONFIRMING = ThreadLocal.withInitial(() -> false);

    private StructureSearchScheduler() {
    }

    public static void search(IMultiController controller, long period) {
        StructureSearchBackoff budget = ((StructureSearchAccess)controller).enhancedcore$searchBackoff();
        if (budget.urgent() || (controller.self().getHolder().getOffset() + period) % 4L == 0L) {
            if (controller.self().getLevel() instanceof ServerLevel level) {
                MinecraftServer server = level.getServer();
                if (acceptsConfirmations(server)) {
                    if (controller.getMultiblockState().hasError() || !controller.isFormed() || budget.requiresFormation()) {
                        long token = budget.begin(System.nanoTime());
                        if (token >= 0L) {
                            Lock lock = controller.getPatternLock();
                            if (!lock.tryLock()) {
                                budget.lockBusy();
                            } else {
                                boolean matched;
                                try {
                                    StructureSearchScheduler.Attempt attempt = new StructureSearchScheduler.Attempt(controller, budget, watches(level), token);
                                    ATTEMPT.set(attempt);
                                    matched = controller.checkPatternWithTryLock();
                                } catch (Error | RuntimeException var16) {
                                    budget.lockBusy();
                                    throw var16;
                                } finally {
                                    ATTEMPT.remove();
                                    lock.unlock();
                                }

                                if (!matched) {
                                    budget.failed(System.nanoTime(), token);
                                } else if (!acceptsConfirmations(server)) {
                                    budget.lockBusy();
                                } else if (budget.queue(token)) {
                                    try {
                                        server.tell(new TickTask(server.getTickCount(), () -> confirm(controller, level, budget, token)));
                                    } catch (Error | RuntimeException var15) {
                                        budget.completed();
                                        throw var15;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean acceptsConfirmations(MinecraftServer server) {
        return server.isRunning() && !server.isStopped();
    }

    private static void confirm(IMultiController controller, ServerLevel level, StructureSearchBackoff budget, long token) {
        try {
            MinecraftServer server = level.getServer();
            if (!server.isSameThread() || !acceptsConfirmations(server) || !budget.current(token)) {
                return;
            }

            Lock lock = controller.getPatternLock();
            if (!lock.tryLock()) {
                return;
            }

            try {
                if (budget.current(token)
                    && controller.self().getLevel() == level
                    && !controller.self().isInValid()
                    && level.isLoaded(controller.self().getPos())
                    && MetaMachine.getMachine(level, controller.self().getPos()) == controller.self()) {
                    CONFIRMING.set(true);
                    if (!((StructureSearchFormationInvoker)controller).enhancedcore$updateStructure(level, false, "formation")) {
                        budget.failed(System.nanoTime(), token);
                    }

                    return;
                }
            } finally {
                CONFIRMING.remove();
                lock.unlock();
            }
        } finally {
            budget.completed();
        }
    }

    public static void observe(BlockPattern pattern, MultiblockState state, BlockPos origin, Direction facing, Direction upwards, boolean flipped) {
        if (state.world instanceof ServerLevel level) {
            StructureSearchScheduler.Attempt attempt = ATTEMPT.get();
            if (attempt == null) {
                if (!CONFIRMING.get()
                    && level.getServer().isSameThread()
                    && state.lastController instanceof StructureSearchAccess access
                    && state.lastController.getMultiblockState() == state) {
                    access.enhancedcore$searchBackoff().wake();
                }
            } else if (attempt.controller.getMultiblockState() == state) {
                BlockPatternAccessor accessor = (BlockPatternAccessor)pattern;
                TraceabilityPredicate[][][] cells = accessor.gtlEnhancedcore$getBlockMatches();
                if (cells.length != 0 && cells[0].length != 0 && cells[0][0].length != 0) {
                    int[] center = accessor.enhanced$getCenterOffset();
                    int depth = 0;

                    for (int[] repetition : pattern.aisleRepetitions) {
                        depth += repetition[1];
                    }

                    int[] xs = new int[]{-center[0], cells[0][0].length - center[0] - 1};
                    int[] ys = new int[]{-center[1], cells[0].length - center[1] - 1};
                    int[] zs = new int[]{-center[4], -center[3] + depth - 1};
                    Bounds bounds = null;

                    for (int x : xs) {
                        for (int y : ys) {
                            for (int z : zs) {
                                BlockPos pos = accessor.enhanced$chamberOffset(x, y, z, facing, upwards, flipped).offset(origin);
                                Bounds point = new Bounds(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
                                bounds = bounds == null ? point : bounds.union(point);
                            }
                        }
                    }

                    attempt.bounds = attempt.bounds == null ? bounds : attempt.bounds.union(bounds);
                    attempt.watches.watch(attempt.budget, attempt.bounds, attempt.token);
                }
            }
        }
    }

    public static StructureSearchWatches watches(ServerLevel level) {
        return ((StructureWorldAccess)MultiblockWorldSavedData.getOrCreate(level)).enhancedcore$searchWatches();
    }

    public static void wake(IMultiController controller) {
        ((StructureSearchAccess)controller).enhancedcore$searchBackoff().wake();
    }

    private static final class Attempt {
        private final IMultiController controller;
        private final StructureSearchBackoff budget;
        private final StructureSearchWatches watches;
        private final long token;
        private Bounds bounds;

        private Attempt(IMultiController controller, StructureSearchBackoff budget, StructureSearchWatches watches, long token) {
            this.controller = controller;
            this.budget = budget;
            this.watches = watches;
            this.token = token;
        }
    }
}

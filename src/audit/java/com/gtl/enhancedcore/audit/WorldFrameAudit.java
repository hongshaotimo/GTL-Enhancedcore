package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import org.gtlcore.gtlcore.api.pattern.BlockPatternAccessor;
import org.gtlcore.gtlcore.api.pattern.GTLCorePatterns;

/** Single-use, isolated world. Sample actual render intervals and server tick intervals independently. */
public final class WorldFrameAudit {
    private final List<String> checks = new ArrayList<>();
    private final List<Object> samples = new ArrayList<>();
    private final List<Long> intervals = new ArrayList<>();
    private volatile MinecraftServer server;
    private volatile Throwable error;
    private volatile int phase;
    private StructurePerformanceWorldChecks fixture;
    private int ticks, controllers, formed;
    private long start, last, heapStart, heapMax, serverStart;

    void start(MinecraftServer server) { this.server = server; }

    private void verifyGroups() {
        // Deliberately synthetic: sharing cannot depend on a machine definition or a file loader.
        var solid = new TraceabilityPredicate();
        var center = new TraceabilityPredicate();
        center.isController = true;
        var builder = FactoryBlockPattern.start().aisleRepeatable(1, 3, "aa", "aa")
                .aisle("aa", "a~").aisle("aa", "aa").aisle("aa", "aa").where('a', solid).where('~', center);
        GTLCorePatterns.group(builder, 2, 2, 1, 4);
        var pattern = builder.build();
        var access = (BlockPatternAccessor) pattern;
        var cells = access.gtlcore$blockMatches();
        var group = access.gtlcore$groups();
        if (cells[0][0] != cells[3][1] || !cells[1][1][1].isController || cells[0][0][1].isController
                || cells[1][1][0] != cells[0][0][1]
                || !Arrays.equals(access.gtlcore$centerOffset(), new int[]{1, 1, 1, 1, 3})
                || group == null || !group.isGrouped() || group.count() != 3 || group.size(2) != 2
                || group.min(2) != 1 || group.max(2) != 4 || group.start(2) != 2
                || !Arrays.equals(pattern.aisleRepetitions[3], new int[]{1, 4}))
            throw new AssertionError("rowShared=" + (cells[0][0] == cells[3][1]) + ", anchor="
                    + Arrays.toString(access.gtlcore$centerOffset()) + ", repeats=" + Arrays.deepToString(pattern.aisleRepetitions)
                    + ", groups=" + (group == null ? "null" : group.count()));
        var mapped = com.gtl.enhancedcore.common.structure.ResourcePatternRows.remap(pattern,
                rule -> rule.isController ? rule : new TraceabilityPredicate(rule));
        var updated = (BlockPatternAccessor) mapped;
        if (updated.gtlcore$blockMatches()[0][0] == cells[0][0] || updated.gtlcore$groups() != group
                || updated.gtlcore$blockMatches()[0][0] != updated.gtlcore$blockMatches()[3][1]
                || updated.gtlcore$blockMatches()[1][1][1] != cells[1][1][1]) throw new AssertionError("remap");
        var fresh = (BlockPatternAccessor) builder.build();
        if (cells[0][0] == fresh.gtlcore$blockMatches()[0][0]) throw new AssertionError("rows leaked between builds");
        checks.add("anonymous_pattern_repeats_groups_controller_and_row_ownership");
    }

    public void serverTick(TickEvent.ServerTickEvent event) {
        if (server == null || event.getServer() != server || event.phase != TickEvent.Phase.END || error != null) return;
        try {
            var level = server.overworld();
            if (phase == 0) {
                verifyGroups();
                var player = server.getPlayerList().getPlayers().getFirst();
                level.setBlockAndUpdate(new BlockPos(0, 99, -16), Blocks.STONE.defaultBlockState());
                player.teleportTo(level, 0.5, 100, -15.5, 0, 14);
                fixture = new StructurePerformanceWorldChecks(level, checks);
                phase = 1;
            } else if (phase == 1 && fixture.tick()) {
                controllers = fixture.loadGrid();
                phase = 2;
            } else if (phase == 2 && ++ticks >= 120) {
                formed = 0;
                for (int i = 0; i < 12; i++) for (int k = 0; k < 8; k++) {
                    var at = new BlockPos(-22 + 4 * i, 96, -4 + 4 * k);
                    if (((MultiblockControllerMachine) MetaMachine.getMachine(level, at)).isFormed()) formed++;
                }
                if (formed == controllers / 2) phase = 3;
                else if (ticks > 400) throw new AssertionError("formed " + formed + "/" + controllers);
            }
        } catch (Throwable failure) { error = failure; }
    }

    boolean frame(Minecraft mc) {
        if (error != null) throw new AssertionError(error);
        if (phase < 3) return false;
        if (mc.screen != null || mc.getOverlay() != null) throw new AssertionError("world view obstructed");
        long now = System.nanoTime();
        var runtime = Runtime.getRuntime();
        long heap = (runtime.totalMemory() - runtime.freeMemory()) >> 20;
        if (start == 0) {
            start = last = now;
            heapStart = heapMax = heap;
            serverStart = server.getTickCount();
            return false;
        }
        intervals.add(now - last);
        last = now;
        heapMax = Math.max(heapMax, heap);
        double elapsed = (now - start) / 1e9;
        boolean pan = !samples.isEmpty();
        if (pan) mc.player.setYRot((float) (46 * Math.sin(elapsed * Math.PI * 0.4)));
        if (elapsed < 12) return false;
        samples.add(Map.of("view", pan ? "pan" : "still", "frameNanos", List.copyOf(intervals),
                "seconds", elapsed, "ticks", server.getTickCount() - serverStart, "serverMsptEma", server.getAverageTickTime(),
                "heapStartMiB", heapStart, "heapEndMiB", heap, "heapMaxMiB", heapMax));
        if (!pan) net.minecraft.client.Screenshot.grab(mc.gameDirectory, "grid.png", mc.getMainRenderTarget(), message -> {});
        intervals.clear(); start = 0;
        return pan;
    }

    Map<String, Object> report() {
        return Map.of("checks", checks, "controllers", controllers, "formed", formed, "samples", samples);
    }
}

package com.gtl.enhancedcore.common.chunk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.performance.structure.*;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** A bounded placement / explicit retry window. Never trigger a new lease on a failed search. */
final class FormationTickets {
    private static final TicketType<Long> TEMP = TicketType.create("gtl_first_formation", Long::compare, 1400);
    private static final Map<MinecraftServer, Budget> BUDGETS = new IdentityHashMap<>();
    private static final int MAX_AREA = 34 * 34, MAX_JOBS = 8, PER_TICK = 8;
    private static final class Budget {
        int tick = -1, remaining, jobs;
        boolean take(int now) {
            if (tick != now) { tick = now; remaining = PER_TICK; }
            if (remaining <= 0) return false;
            remaining--; return true;
        }
    }
    private static final class Job {
        final long pos;
        final UUID owner, team;
        final int expires;
        final List<Long> held = new ArrayList<>();
        StructureSearchWatches.Bounds bounds;
        int next, finish;
        Job(long pos, UUID owner, UUID team, int tick) {
            this.pos = pos; this.owner = owner; this.team = team; expires = tick + 1200;
        }
    }
    private final Map<Long, Job> jobs = new LinkedHashMap<>();
    static void stop(MinecraftServer server) { BUDGETS.remove(server); }
    void arm(ServerLevel l, long pos, UUID owner, UUID team) {
        var budget = BUDGETS.computeIfAbsent(l.getServer(), s -> new Budget());
        if (jobs.containsKey(pos) || budget.jobs >= MAX_JOBS) return;
        jobs.put(pos, new Job(pos, owner, team, l.getServer().getTickCount()));
        budget.jobs++;
    }
    void clear(ServerLevel l) {
        for (var pos : List.copyOf(jobs.keySet())) cancel(l, pos);
    }
    void cancel(ServerLevel l, long pos) {
        var job = jobs.remove(pos);
        if (job == null) return;
        var budget = BUDGETS.get(l.getServer());
        if (budget != null) budget.jobs--;
        for (long key : job.held) l.getChunkSource().removeRegionTicket(TEMP, new ChunkPos(key), 0, pos);
    }
    void tick(ServerLevel l) {
        if (jobs.isEmpty()) return;
        int now = l.getServer().getTickCount();
        for (var job : List.copyOf(jobs.values()))
            if (!step(l, job, now)) cancel(l, job.pos);
    }
    private boolean step(ServerLevel l, Job j, int now) {
        var pos = BlockPos.of(j.pos);
        var player = l.getServer().getPlayerList().getPlayer(j.owner);
        if (now >= j.expires || player == null || player.serverLevel() != l || !l.hasChunkAt(pos)
                || !(MetaMachine.getMachine(l, pos) instanceof MultiblockControllerMachine m)) return false;
        if (m.isFormed()) return true; // hold through the controller's commit
        if (j.finish != 0) return now < j.finish;
        if (j.bounds == null) {
            if (!(m instanceof StructureSearchAccess access)) return false;
            var bounds = StructureSearchScheduler.watches(l).bounds(access.enhancedcore$searchBackoff());
            if (bounds == null) return true;
            int dx = (bounds.maxX() >> 4) - (bounds.minX() >> 4) + 1;
            int dz = (bounds.maxZ() >> 4) - (bounds.minZ() >> 4) + 1;
            var data = MachineLand.team(j.owner, j.team);
            if (data == null || dx <= 0 || dz <= 0 || (long)dx * dz > Math.min(MAX_AREA, data.getMaxClaimChunks())
                    || (long)dx * dz > data.getMaxForceLoadChunks()) return false;
            j.bounds = bounds;
        }
        var b = j.bounds;
        int x0 = b.minX() >> 4, z0 = b.minZ() >> 4;
        int width = (b.maxX() >> 4) - x0 + 1, size = width * ((b.maxZ() >> 4) - z0 + 1);
        var manager = FTBChunksAPI.api().getManager();
        while (j.next < size) {
            int x = x0 + j.next % width, z = z0 + j.next / width;
            var cp = new ChunkPos(x, z);
            if (!l.getWorldBorder().isWithinBounds(cp)) return false;
            var loc = MachineLand.dim(l, cp.toLong());
            var c = manager.getChunk(loc);
            if (c != null && !MachineLand.ours(c, j.team)) return false;
            if (!l.hasChunk(x, z)) {
                if (!BUDGETS.get(l.getServer()).take(now)) return true;
                var data = MachineLand.team(j.owner, j.team);
                if (data == null || c == null && !data.claim(player.createCommandSourceStack().withPermission(0), loc, true).isSuccess())
                    return false;
                l.getChunkSource().addRegionTicket(TEMP, cp, 0, j.pos);
                j.held.add(cp.toLong());
            }
            j.next++;
        }
        StructureSearchScheduler.wake(m);
        j.finish = now + 400;
        return !j.held.isEmpty();
    }
}

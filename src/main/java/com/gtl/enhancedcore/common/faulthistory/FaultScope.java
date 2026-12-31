package com.gtl.enhancedcore.common.faulthistory;

import appeng.api.networking.IGrid;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import com.gtl.enhancedcore.common.grid.FaultGrid;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.ordertrace.TraceSessions;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;

/** A rank never confers access. Members are resolved again for every outgoing page and every action. */
final class FaultScope {
    enum Kind { NETWORK, LAND, LOCAL }
    final Kind kind;
    final long generation;
    private final UUID team;
    private final WeakReference<IGrid> network;
    private final WeakReference<MetaMachine> home;

    static boolean see(ServerPlayer p, MetaMachine machine) {
        if (p == null || !p.isAlive() || p.isSpectator() || p.hasDisconnected()
                || !(machine instanceof WorkableMultiblockMachine m) || p.serverLevel() != m.getLevel()
                || !MaterialOrders.visible(p, m)) return false;
        if (m.isFormed()) for (var part : m.getParts())
            if (part instanceof IGridConnectedMachine && !MaterialOrders.visible(p, part)) return false;
        return true;
    }
    static boolean menu(ServerPlayer p, MetaMachine m) {
        return p.containerMenu instanceof ModularUIContainer ui && ui.getModularUI().holder == m
                && (p.distanceToSqr(m.getPos().getCenter()) <= 64 || TraceSessions.authorized(p, m)) && see(p, m);
    }
    static MetaMachine attached(FaultLedger.Device d) {
        if (d == null || d.evicted || d.attached == null || !(d.attached.get() instanceof MetaMachine m)
                || m.getHolder().getSelf().isRemoved() || !d.site.id().equals(FaultGrid.identity(m))) return null;
        return m;
    }
    private static IGrid network(MetaMachine m) {
        IGrid result = null;
        if (m instanceof WorkableMultiblockMachine machine && machine.isFormed()) {
            for (var part : machine.getParts()) {
                if (!(part instanceof IGridConnectedMachine c) || !c.getMainNode().isActive()) continue;
                var grid = c.getMainNode().getGrid();
                if (grid != null && result != null && grid != result) return null;
                if (grid != null) result = grid;
            }
        }
        return result;
    }
    private static UUID team(ServerPlayer p, MetaMachine m) {
        if (!FTBChunksAPI.api().isManagerLoaded()) return null;
        var claim = FTBChunksAPI.api().getManager().getChunk(new ChunkDimPos(p.serverLevel(), m.getPos()));
        if (claim == null) return null;
        var team = claim.getTeamData().getTeam();
        return team.getMembers().contains(p.getUUID()) ? team.getId() : null;
    }

    FaultScope(ServerPlayer p, MetaMachine origin) {
        var grid = network(origin);
        generation = grid == null ? 0 : MaterialTraceAccess.generation(grid);
        team = generation > 0 ? null : team(p, origin);
        kind = generation > 0 ? Kind.NETWORK : team != null ? Kind.LAND : Kind.LOCAL;
        network = new WeakReference<>(grid);
        home = new WeakReference<>(origin);
    }
    boolean allows(ServerPlayer p, MetaMachine target) {
        if (!see(p, target)) return false;
        return switch (kind) {
            case LOCAL -> home.get() == target;
            case LAND -> team.equals(team(p, target));
            case NETWORK -> {
                var g = network.get();
                yield g != null && g == network(target) && generation == MaterialTraceAccess.generation(g);
            }
        };
    }
    boolean valid(ServerPlayer p, MetaMachine origin) {
        return origin == home.get() && allows(p, origin);
    }
}

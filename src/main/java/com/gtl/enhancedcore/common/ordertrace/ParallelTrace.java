package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.grid.GridAccess;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** No generation of receipts or machine IDs, and no access to the mutable order index. */
public final class ParallelTrace {
    private ParallelTrace() {}
    public record Id(UUID order, UUID plan, UUID dispatch, UUID buffer, UUID machine, long patterns) {}
    public static Id identity(IvJob job) {
        var t = job.trace;
        return t == null ? null : new Id(t.order, t.plan, t.dispatch, t.buffer, t.machine, t.operations);
    }
    public static boolean same(Id id, IvJob job) {
        var t = job.trace;
        if (t == null || id == null) return id == null && t == null;
        return id.order.equals(t.order) && id.plan.equals(t.plan) && id.dispatch.equals(t.dispatch)
                && id.buffer.equals(t.buffer) && id.machine.equals(t.machine) && id.patterns == t.operations;
    }
    public static appeng.api.stacks.GenericStack acceptingGoal(IvJob job) {
        return DispatchBook.acceptingGoal(job);
    }
    public static UUID remoteTask(ServerPlayer p, MetaMachine m) {
        return TraceSessions.viewingTask(p, m);
    }
    public static boolean localOrLease(ServerPlayer p, MetaMachine m) {
        return !TraceSessions.remote(p) ? p.distanceToSqr(m.getPos().getCenter()) <= 64 : TraceSessions.authorized(p, m);
    }
    public static AEKey product(IvJob job) { return job.trace == null ? null : job.trace.output; }
    public static boolean relates(IvJob job, AEKey key) {
        var t = job.trace;
        return t != null && key != null && (key.equals(t.output) || t.inputs.containsKey(key));
    }
    public static boolean allowed(ServerPlayer p, MetaMachine m) {
        return p != null && m != null && p.serverLevel() == m.getLevel() && TraceTarget.present(p, TraceTarget.entity(m))
                && GridAccess.at(p.serverLevel(), m.getPos()) == m;
    }
    public static boolean valid(ServerPlayer p, MetaMachine m, MEPatternBufferPartMachine buffer, IvJob job, IGrid grid) {
        if (p == null || grid == null || job == null || buffer == null || !(m instanceof WorkableMultiblockMachine controller)
                || p.serverLevel() != m.getLevel() || p.serverLevel() != buffer.getLevel() || buffer.getGrid() != grid) return false;
        if (job.trace != null) {
            // resolve verifies both loaded holders and their current claim, network and dispatch binding.
            if (!job.trace.position.equals(m.getPos())) return false;
            var t = TraceTarget.resolve(p, grid, buffer, null, job, false);
            return t != null && t.control() == m && t.job() == job && t.online();
        }
        if (!allowed(p, m) || !allowed(p, buffer) || !buffer.getMainNode().isActive()) return false;
        var state = IvBuffers.state(buffer);
        return state != null && state.healthy() && state.owner.equals(IvBuffers.ownerKey(controller))
                && state.jobs.contains(job) && IvBuffers.controller(buffer) == controller;
    }
    public static boolean patternValid(ServerPlayer p, MetaMachine m, MEPatternBufferPartMachine buffer, IvJob job, IGrid grid) {
        if (job == null || job.trace == null || !valid(p, m, buffer, job, grid)) return false;
        var t = TraceTarget.resolve(p, grid, buffer, null, job, false);
        return t != null && t.slot() >= 0 && t.valid(p, grid, TraceView.PATTERN);
    }
}

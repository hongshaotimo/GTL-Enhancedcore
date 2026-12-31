package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import static com.gtl.enhancedcore.common.faulthistory.FaultRuntime.*;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.FaultTargets;
import com.gtl.enhancedcore.common.ordertrace.ParallelTrace;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Ephemeral, server-side view. The caller owns the menu and validates its revision before each call. */
public final class FaultHistoryAccess {
    private FaultHistoryAccess() {}
    public record Summary(long id, boolean active, String reason, long durationMillis,
                          long atMillis, Component text, boolean partial) {}
    public record Page(List<Summary> rows, int next, long revision, boolean partial) {}
    public record Coverage(long observedMillis, long unknownMillis, long workingMillis, long ticks, boolean partial) {}

    record Branch(MEPatternBufferPartMachine source, IvJob job, IGrid grid, long generation, Link link) {
        boolean ended() { return link != null && FaultTargets.ended(link.order(), link.plan()); }
        DiagnosticQuery query(ServerPlayer p, MetaMachine m, Event e, long session, long revision) {
            return new DiagnosticQuery(p, DiagnosticQuery.Source.FAULT, session, revision, grid, generation,
                    link == null ? null : link.order(), link == null ? null : link.plan(),
                    link == null ? null : link.dispatch(), m, e.task, e.scene.batch(), null, e.at, book.clock.now);
        }
    }

    static Branch branch(ServerPlayer p, MetaMachine m, Event e) {
        if (e.scene.epoch() != epoch || e.source == null || !(e.source.get() instanceof MEPatternBufferPartMachine source)) return null;
        var grid = source.getGrid();
        if (grid == null) return null;
        long generation = MaterialTraceAccess.generation(grid);
        var link = e.scene.link();
        if (generation <= 0 || link != null && generation != link.generation()) return null;
        if (e.job != null && e.job.get() instanceof IvJob job && e.task.equals(job.id) && !job.done()
                && ParallelTrace.valid(p, m, source, job, grid)) {
            if (link == null ? job.trace != null : !link.equals(FaultPeers.link(m, job, source))) return null;
            return new Branch(source, job, grid, generation, link);
        }
        if (link == null || e.open() || !FaultTargets.retained(p, m, source, grid, link.controller(), link.buffer(),
                link.order(), link.plan(), link.dispatch(), null)) return null;
        return new Branch(source, null, grid, generation, link);
    }

    static AEKey key(Event e) {
        return e.material != null && e.material.get() instanceof AEKey key ? key : null;
    }

    private static boolean local(DiagnosticQuery q) {
        return (q.source() == DiagnosticQuery.Source.METER || q.source() == DiagnosticQuery.Source.MACHINE)
                && q.grid() == null && q.generation() == 0 && q.order() == null && q.plan() == null
                && q.dispatch() == null && q.task() == null && q.batch() == 0 && q.key() == null;
    }
    private static Device target(DiagnosticQuery q) {
        if (q == null || q.viewer() == null || !q.viewer().server.isSameThread() || q.source() == null || book == null
                || q.session() <= 0 || q.revision() < 0
                || q.toMillis() < 0 || q.fromMillis() > book.clock.now || q.toMillis() > 0 && q.toMillis() < book.clock.now - FaultClock.HOUR
                || q.fromMillis() < 0 || (q.toMillis() > 0 && q.toMillis() < q.fromMillis()) || q.batch() < 0
                || !FaultScope.see(q.viewer(), q.machine())) return null;
        if (!local(q) && (q.grid() == null || q.generation() <= 0 || q.generation() != MaterialTraceAccess.generation(q.grid())
                || (q.task() == null && q.dispatch() == null))) return null;
        return get(q.machine(), false);
    }
    private static boolean matches(DiagnosticQuery q, Event e) {
        if (local(q)) return true;
        if (!e.fault() || e.task.equals(MACHINE) || q.task() != null && !q.task().equals(e.task)
                || q.batch() > 0 && e.scene.batch() != q.batch()) return false;
        var l = e.scene.link();
        if (l != null) {
            if (!l.order().equals(q.order()) || !l.plan().equals(q.plan()) || !l.dispatch().equals(q.dispatch())
                    || l.generation() != q.generation()) return false;
        } else if (q.source() == DiagnosticQuery.Source.ORDER || q.dispatch() != null
                || q.plan() != null || q.order() != null || q.task() == null) return false;
        var b = branch(q.viewer(), q.machine(), e);
        if (b == null || b.ended() || b.grid() != q.grid() || b.generation() != q.generation()) return false;
        // No dispatch and no batch: decline an unnumbered lookup when the host cannot
        // distinguish the actual job (including an ID shared by two different buffers).
        if (l == null && q.batch() == 0 && FaultPeers.snapshot(q.machine(), b.job()) == null) return false;
        var key = q.key();
        if (key == null || key.equals(key(e))) return true;
        if (b.job != null) return ParallelTrace.relates(b.job, key);
        return l != null && FaultTargets.retained(q.viewer(), q.machine(), b.source, b.grid, l.controller(),
                l.buffer(), l.order(), l.plan(), l.dispatch(), key);
    }
    private static List<Event> events(Device d, DiagnosticQuery q, boolean active) {
        return d.events(Math.max(book.clock.now - FaultClock.HOUR, q.fromMillis()),
                q.toMillis() > 0 ? q.toMillis() : book.clock.now, active);
    }

    /** No extra alert count. Current and most recent closed evidence can be requested separately. */
    public static Summary summary(DiagnosticQuery q) {
        var rows = page(q, 0, 1).rows();
        return rows.isEmpty() ? null : rows.getFirst();
    }
    public static Summary latest(DiagnosticQuery q, boolean active) {
        try {
            var d = target(q);
            if (d != null) for (var e : events(d, q, active))
                if (e.fault() && e.open() == active && matches(q, e)) return present(d, e);
        } catch (RuntimeException unavailable) { failures++; }
        return null;
    }
    private static Summary present(Device d, Event e) {
        return new Summary(e.id, e.open(), e.reason.name(), e.elapsed(book.clock), e.at,
                FaultText.summary(e), d.lost > 0);
    }
    public static Page page(DiagnosticQuery q, int cursor, int limit) {
        long revision = q == null ? 0 : q.revision();
        try {
            Device d = cursor < 0 || cursor >= MAX_LIVE + MAX_HISTORY || limit < 1 ? null : target(q);
            if (d != null) {
                var rows = new ArrayList<Summary>();
                int pos = 0, next = -1;
                for (var e : events(d, q, false)) {
                    if (!matches(q, e) || pos++ < cursor) continue;
                    if (rows.size() >= Math.min(16, limit)) { next = cursor + rows.size(); break; }
                    rows.add(present(d, e));
                }
                return new Page(List.copyOf(rows), next, revision, d.lost > 0);
            }
        } catch (RuntimeException unavailable) { failures++; }
        return new Page(List.of(), -1, revision, true);
    }
    public static List<Component> detail(DiagnosticQuery q, long id) {
        try {
            Device d = target(q);
            if (d != null) for (var e : events(d, q, false))
                if (e.id == id && matches(q, e)) return FaultText.detail(q.viewer(), d, e);
        } catch (RuntimeException unavailable) { failures++; }
        return List.of();
    }
    /** Machine coverage only. Never offer a machine-wide denominator as coverage for a single branch. */
    public static Coverage coverage(DiagnosticQuery q) {
        try {
            Device d = target(q);
            if (d != null && local(q)) {
                var range = book.clock.between(q.fromMillis(), q.toMillis());
                if (range == null) return null;
                var t = d.totals(range);
                return new Coverage(t.observed, range.length() - t.observed, t.work(), t.ticks,
                        t.clipped || q.fromMillis() > 0 && q.fromMillis() < range.from());
            }
        } catch (RuntimeException unavailable) { failures++; }
        return null;
    }
}

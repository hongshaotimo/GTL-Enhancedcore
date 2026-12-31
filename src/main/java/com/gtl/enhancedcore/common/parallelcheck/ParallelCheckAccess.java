package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.*;
import static com.gtl.enhancedcore.common.parallelcheck.ParallelText.*;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.ParallelTrace;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Only on the server thread. The caller owns the live menu, its revision and the validated network. */
public final class ParallelCheckAccess {
    private ParallelCheckAccess() {}
    public record Snapshot(UUID task, long batch, Long want, Long grant, Long reserved, Long actual, String stage, String reason) {}
    public record Shortage(AEKey key, long target, java.math.BigInteger shortage, boolean joint) {}
    public record Recent(String reason, long ticks, long observed, long elapsedMillis, long working, Component text) {}
    public record Summary(Component text, String reason, long atMillis, UUID task, long batch, Long actual, Long reserved,
                          AEKey material, Recent recent) {}
    public record Page(List<Component> rows, int next, long revision, boolean partial) {}

    public static long batch(Object machine, Object task) {
        var host = ParallelSignals.find(machine);
        if (host == null) return 0;
        var expected = task instanceof IvJob job ? job : null;
        var id = expected != null ? expected.id : task instanceof UUID uuid ? uuid : null;
        if (id == null) return 0;
        var r = host.jobs.get(id);
        if (r != null) return expected == null || r.job.get() == expected ? r.batch : 0;
        var stamp = host.stamp(id);
        return stamp == null || expected != null && stamp.job().get() != expected ? 0 : stamp.batch();
    }
    /** Prefer the concrete ticket in synchronous engine callbacks, including overflow rows. */
    public static Snapshot snapshotForJob(Object machine, IvJob job) {
        return job == null ? null : snapshot(machine, job.id, job);
    }
    public static Snapshot snapshot(Object machine, UUID task) {
        return snapshot(machine, task, null);
    }
    private static Snapshot snapshot(Object machine, UUID task, IvJob expected) {
        var host = ParallelSignals.find(machine);
        var r = host == null ? null : host.jobs.get(task);
        if (r == null) {
            var stamp = host == null ? null : host.stamp(task);
            var job = stamp == null ? null : stamp.job().get();
            if (job == null || expected != null && job != expected) return null;
            return new Snapshot(task, stamp.batch(), null, null,
                    job.active() ? known(host.mode == Mode.ISOLATED ? job.parallel : job.nativeCapacity) : null,
                    job.active() ? known(job.parallel) : null, job.active() ? "RUNNING" : "OUTPUT", "UNKNOWN");
        }
        if (expected != null && r.job.get() != expected) return null;
        var b = r.bounds;
        return new Snapshot(task, r.batch, known(b.want), known(b.grant), known(b.reserved), known(b.actual),
                r.stage.name(), r.reason.name());
    }
    /** Current admission evidence only. A shortage for a hypothetical target is not a withdrawal. */
    public static Shortage shortage(Object machine, UUID task) {
        var host = ParallelSignals.find(machine);
        var r = host == null ? null : host.jobs.get(task);
        var row = r == null ? null : r.limiting();
        if (row == null || row.key() == null || row.ambiguous()) return null;
        long target = r.bounds.limit;
        return new Shortage(row.key(), target, row.shortage(target), row.joint());
    }
    /** Called at the end of a valid ProductionMeter sample. Multiple viewers share one observation. */
    public static void observe(Object machine) {
        observe(machine, null);
    }
    /** Accept the completed meter classification only, without re-reading its workers or inventory. */
    public static void observe(Object machine, String meterState) {
        if (machine instanceof MetaMachine m) ParallelSignals.subscribe(m, true, meterState);
    }
    private static boolean machineOnly(DiagnosticQuery q) {
        return (q.source() == DiagnosticQuery.Source.METER || q.source() == DiagnosticQuery.Source.MACHINE)
                && q.task() == null && q.batch() == 0 && q.order() == null && q.plan() == null
                && q.dispatch() == null && q.grid() == null && q.generation() == 0 && q.key() == null;
    }
    private static ParallelSignals resolve(DiagnosticQuery q) {
        if (q == null || q.viewer() == null || !q.viewer().server.isSameThread() || q.source() == null
                || q.session() <= 0 || q.revision() < 0 || q.batch() < 0 || q.fromMillis() < 0 || q.toMillis() < 0
                || q.toMillis() > 0 && q.fromMillis() > q.toMillis()
                || !q.viewer().isAlive() || q.viewer().isRemoved() || q.viewer().isSpectator()
                || !ParallelTrace.allowed(q.viewer(), q.machine())) return null;
        var s = ParallelSignals.find(q.machine());
        if (machineOnly(q)) return s;
        if (s == null || q.task() == null || q.generation() <= 0 || q.grid() == null
                || MaterialTraceAccess.generation(q.grid()) != q.generation()) return null;
        if (s.count > ParallelSignals.LIVE) s.directory().target(q.task(), q.viewer().server.getTickCount());
        var r = select(s, q.task(), q.batch());
        if (r == null || r.job == null || r.generation != q.generation()) return null;
        var j = r.job.get();
        if (!ParallelTrace.valid(q.viewer(), q.machine(), r.buffer.get(), j, q.grid())) return null;
        if (r.link != null) {
            if (!r.link.order().equals(q.order()) || !r.link.plan().equals(q.plan())
                    || !r.link.dispatch().equals(q.dispatch()) || !ParallelTrace.same(r.link, j)) return null;
        } else if (q.order() != null || q.plan() != null || q.dispatch() != null
                || q.source() == DiagnosticQuery.Source.ORDER) return null;
        var key = q.key();
        if (key != null && !ParallelTrace.relates(j, key) && !j.inventory.containsKey(key) && !j.pending.containsKey(key)
                && !j.completion.containsKey(key) && r.materials.stream().noneMatch(row -> key.equals(row.key()))) return null;
        if (!r.live() && (q.fromMillis() > 0 && r.last < q.fromMillis() || q.toMillis() > 0 && r.at > q.toMillis())) return null;
        return s;
    }
    static ParallelRecord select(ParallelSignals s, UUID task, long batch) {
        if (s == null) return null;
        if (task == null) return s.current != null ? s.current : s.lastStart;
        if (s.mode == Mode.ORDINARY && s.ordinary != null && s.ordinary.task.equals(task)
                && (batch == 0 || batch == s.ordinary.batch)) return s.ordinary;
        var r = s.jobs.get(task);
        if (r != null && (batch == 0 || batch == r.batch)) return r;
        if (batch <= 0) return null;
        if (s.lastStart != null && s.lastStart.task.equals(task) && s.lastStart.batch == batch) return s.lastStart;
        for (var h : s.history) if (h.task.equals(task) && h.batch == batch) return h;
        return null;
    }
    static ParallelWindow window(ParallelSignals s) {
        if (s == null || s.window == null) return null;
        var m = s.host.get();
        if (m == null || !(m.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return null;
        s.window.expireBefore(level.getServer().getTickCount());
        return s.window;
    }
    static Recent recent(ParallelSignals s) {
        var w = window(s);
        if (w == null || w.observed() == 0) return null;
        Reason reason = w.main();
        return new Recent(reason.name(), w.ticks(reason), w.observed(), w.elapsedMillis(), w.working(), recentTitle(w));
    }
    public static Summary summary(DiagnosticQuery q) {
        try {
            var s = resolve(q);
            if (s == null) return null;
            if (machineOnly(q)) {
                var recent = recent(s);
                return recent == null ? null : new Summary(recent.text(), recent.reason(), s.now, null, 0,
                        s.partial || s.wideActual != null ? null : known(s.actual), s.pool < 0 || s.wideUsed != null ? null : known(s.used), null, recent);
            }
            var r = select(s, q.task(), q.batch());
            var limit = r.limiting();
            return new Summary(headline(r), r.reason.name(), r.at, r.task, r.batch, known(r.bounds.actual),
                    known(r.bounds.reserved), limit == null ? null : limit.key(), null);
        } catch (RuntimeException ex) { ParallelSignals.errors++; return null; }
    }
    public static Page page(DiagnosticQuery q, int cursor, int limit) {
        var empty = new Page(List.of(), -1, q == null ? 0 : q.revision(), true);
        if (cursor < 0 || cursor > 256 || limit < 1) return empty;
        try {
            var s = resolve(q);
            if (s == null) return empty;
            var r = machineOnly(q) ? null : select(s, q.task(), q.batch());
            if (r != null) {
                var slice = evidence(q.viewer(), r, 0, cursor, Math.min(16, limit));
                if (slice.entries.isEmpty()) return empty;
                return new Page(List.copyOf(slice.entries), slice.more() ? slice.end : -1, q.revision(), s.partial || r.truncated);
            }
            var rows = recentRows(s);
            if (cursor >= rows.size()) return empty;
            int end = Math.min(cursor + Math.min(limit, 16), rows.size());
            return new Page(List.copyOf(rows.subList(cursor, end)), end == rows.size() ? -1 : end, q.revision(),
                    s.partial || s.window == null || s.window.missing() > 0);
        } catch (RuntimeException ex) { ParallelSignals.errors++; return empty; }
    }
}

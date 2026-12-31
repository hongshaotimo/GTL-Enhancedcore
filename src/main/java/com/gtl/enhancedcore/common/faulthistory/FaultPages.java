package com.gtl.enhancedcore.common.faulthistory;

import static com.gtl.enhancedcore.common.faulthistory.FaultLedger.*;
import com.gtl.enhancedcore.common.faulthistory.FaultLedger.Device;
import static com.gtl.enhancedcore.common.faulthistory.FaultProtocol.*;
import static com.gtl.enhancedcore.common.faulthistory.FaultRuntime.*;
import static com.gtl.enhancedcore.common.faulthistory.FaultText.*;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.assembly.AssemblyManagerNetwork;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.common.parallelcheck.ParallelCheckAccess;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Project only the visible page. No execution paths are called to explain missing historical fields. */
final class FaultPages {
    private FaultPages() {}
    static Frame render(FaultSession s, ServerPlayer p, MetaMachine home, MetaMachine current) {
        var f = new Frame(s.tab);
        f.data.putInt("window", s.duration);
        if (s.meter) f.data.putString("address", current.getPos().toShortString());
        f.data.putBoolean("remote", s.selected != null);
        if (s.tab != Tab.LIST || s.selected != null) f.allow(Action.BACK);
        if (s.tab == Tab.LIST || s.tab == Tab.STATS || s.tab == Tab.RANK) {
            f.allow(Action.LIST);
            f.allow(Action.STATS);
            if (s.meter) f.allow(Action.RANK);
        }
        if (s.tab == Tab.RANK && s.scope != null && book != null) {
            ranking(s, f, p, home);
            return f;
        }
        var d = get(current, false);
        if (d == null || book == null) {
            f.label("title", name(current));
            f.label("note", tr("uncovered"));
            return f;
        }
        f.data.putBoolean("clipped", d.lost > 0);
        if (s.tab == Tab.LIST || s.tab == Tab.GROUP || s.tab == Tab.STATS) f.label("title", name(current));
        switch (s.tab) {
            case LIST, GROUP -> history(s, f, p, current, d);
            case STATS -> stats(s, f, d);
            case DETAIL, EVIDENCE, ACTIONS -> detail(s, f, p, current, d);
            case PARALLEL -> parallel(s, f, p, current, d);
            default -> f.label("note", tr("unavailable"));
        }
        return f;
    }

    static int range(FaultSession s, Frame f, int count) {
        int offset = Math.min(s.page(), Math.max(0, (count - 1) / ROWS * ROWS));
        s.page(offset);
        f.data.putInt("page", offset / ROWS + 1);
        f.data.putInt("pages", Math.max(1, (count + ROWS - 1) / ROWS));
        if (offset > 0) f.allow(Action.PREV);
        if (count > offset + ROWS) f.allow(Action.NEXT);
        return offset;
    }
    private static boolean together(Event recent, Event earlier) {
        if (recent.phase != earlier.phase || recent.reason != earlier.reason || earlier.outcome != recent.outcome
                || !earlier.scene.material().isEmpty() || !recent.scene.material().isEmpty()) return false;
        if (recent.start == earlier.start && (recent.open() || recent.endedAt == earlier.endedAt)) return true;
        return !earlier.open() && earlier.task.equals(recent.task)
                && java.util.Objects.equals(earlier.scene.link(), recent.scene.link())
                && earlier.scene.slot() == recent.scene.slot() && earlier.scene.batch() == recent.scene.batch()
                && recent.at >= earlier.endedAt && recent.at - earlier.endedAt <= 20_000;
    }
    private static void history(FaultSession s, Frame f, ServerPlayer p, MetaMachine m, Device d) {
        var c = book.clock;
        boolean grouped = s.tab == Tab.GROUP;
        var rows = d.events(c.now - FaultClock.HOUR, c.now, !grouped && s.openOnly);
        if (grouped) {
            rows.removeIf(e -> !s.folded.contains(e.id));
            f.label("note", tr("group", rows.size()));
        } else {
            f.allow(Action.FILTER);
            f.data.putBoolean("filter", s.openOnly);
            var totals = d.ranking(FaultClock.HOUR);
            var state = d.until() < c.tick ? Mode.UNKNOWN : d.mode;
            f.label("note", tr("observed", mode(state), duration(totals.observed)));
            if (s.meter) {
                var summary = ParallelCheckAccess.summary(machine(s, p, m));
                f.allow(Action.PARALLEL);
                f.label("parallel", summary == null ? tr("parallel_pending") : summary.text());
            }
        }
        if (rows.isEmpty()) {
            f.label("empty", tr(grouped ? "stale" : d.lost > 0 ? "clipped"
                    : d.ranking(FaultClock.HOUR).observed == 0 ? "unsampled" : "clear"));
            return;
        }
        var groups = new ArrayList<List<Event>>();
        for (var e : rows) {
            if (grouped || groups.isEmpty() || !together(groups.getLast().getLast(), e)) groups.add(new ArrayList<>());
            groups.getLast().add(e);
        }
        f.allow(Action.SELECT);
        int start = range(s, f, groups.size());
        for (int i = start; i < groups.size() && i < start + ROWS; i++) {
            var group = groups.get(i);
            var e = group.getFirst();
            long elapsed = 0, last = -1;
            for (var t : group) if (t.start != last) { elapsed += t.elapsed(c); last = t.start; }
            var cause = group.size() > 1 ? tr(e.start == group.getLast().start ? "simultaneous" : "repeat",
                    reason(e.reason), group.size()) : reason(e.reason);
            var extra = grouped ? tr("task_tip", e.task.equals(MACHINE) ? tr("machine") : e.task.toString(),
                    e.scene.batch() > 0 ? e.scene.batch() : "?") : summary(e);
            f.row(!e.fault() ? 3 : e.open() ? 2 : e.outcome == End.RECOVERED ? 1 : 0,
                    Component.literal(when(e)), cause, point(e) ? tr("point") : duration(elapsed), state(e.outcome), extra);
            s.choices.add(new FaultSession.Choice(null, group.stream().map(v -> v.id).toList()));
        }
    }

    private static void ranking(FaultSession s, Frame f, ServerPlayer p, MetaMachine home) {
        if (s.query == null) s.query = new FaultRanking(p, home, s.scope, s.order, s.rankedOnly, s.window());
        s.query.update();
        var rows = s.query.result();
        f.allow(Action.SORT);
        f.allow(Action.FILTER);
        f.allow(Action.WINDOW);
        f.data.putInt("sort", s.order.ordinal());
        f.data.putBoolean("filter", s.rankedOnly);
        f.data.putBoolean("clipped", s.query.partial());
        f.label("title", tr("scope." + s.scope.kind.name().toLowerCase(Locale.ROOT)));
        f.label("note", tr("rank_note"));
        if (rows.isEmpty()) {
            f.label("empty", tr(s.query.collecting() ? "collecting" : s.query.partial() ? "clipped" : "no_ranks"));
            return;
        }
        int offset = range(s, f, rows.size());
        for (int i = offset; i < Math.min(rows.size(), offset + ROWS); i++) {
            var r = rows.get(i);
            var target = FaultScope.attached(book.devices.get(r.device()));
            if (!s.scope.allows(p, target)) {
                s.resetRank();
                f.data.putBoolean("clipped", true);
                f.data.remove("pages");
                f.data.remove("page");
                f.mask &= ~(Action.PREV.mask() | Action.NEXT.mask());
                break;
            }
            if (r.clipped()) f.data.putBoolean("clipped", true);
            f.allow(Action.SELECT);
            var hover = tr("rank_tip", r.live() ? state(End.OPEN) : tr("past"), duration(r.partial()),
                    time(r.recent(), zone));
            Component cause = r.live() ? tr("live_reason", reason(r.reason())) : reason(r.reason());
            if (r.count() == 0) hover = tr("task_impact", hover);
            f.row(r.live() ? 2 : 0, name(target), cause, r.count() == 0 ? tr("task_only") : tr("count", r.count()),
                    duration(r.down()), tr("pair", hover, target.getPos().toShortString()));
            s.choices.add(new FaultSession.Choice(r.device(), List.of()));
        }
    }

    private static void stats(FaultSession s, Frame f, Device d) {
        f.allow(Action.WINDOW);
        var t = d.ranking(s.window());
        f.label("note", rate(t));
        var rows = new ArrayList<Component>();
        rows.add(tr("coverage", duration(t.observed), duration(s.window() - t.observed)));
        rows.add(tr("work", duration(t.work()), duration(t.partial)));
        rows.add(tr("down", duration(t.down), t.incidents));
        rows.add(tr("waiting", duration(t.times[Mode.IDLE.ordinal()]), duration(t.times[Mode.QUEUE.ordinal()])));
        rows.add(tr("pause", duration(t.times[Mode.PAUSED.ordinal()]), t.ticks));
        rows.add(tr("basis"));
        for (var r : Reason.values()) if (t.reasons[r.ordinal()] > 0)
            rows.add(tr("pair", reason(r), duration(t.reasons[r.ordinal()])));
        rows.add(tr("measure_basis"));
        int start = range(s, f, rows.size());
        for (int i = start; i < rows.size() && i < start + ROWS; i++) f.row(i == 1 ? 1 : i == 2 && t.down > 0 ? 2 : 0, rows.get(i));
    }

    private static void detail(FaultSession s, Frame f, ServerPlayer p, MetaMachine m, Device d) {
        var e = s.event(d);
        if (e == null) { s.evidence.clear(); f.label("note", tr("stale")); return; }
        var scene = e.scene;
        f.data.putBoolean("active", e.open() && e.fault());
        if (s.tab == Tab.EVIDENCE) {
            s.evidence.page(s, f, p, d, e);
            return;
        }
        f.label("title", reason(e.reason));
        f.label("note", interval(e));
        var branch = FaultHistoryAccess.branch(p, m, e);
        boolean finished = branch != null && branch.ended();
        if (finished) f.label("title", tr("pair", reason(e.reason), tr("finished")));
        if (branch != null && !finished) {
            if (branch.link() != null) f.allow(Action.ORDER);
            if (FaultHistoryAccess.key(e) != null) f.allow(Action.MATERIAL);
            if (branch.job() != null && scene.batch() > 0) f.allow(Action.PARALLEL);
            if (branch.job() != null && s.tab == Tab.ACTIONS && FaultTargets.near(p, branch.source())
                    && ParallelTrace.patternValid(p, m, branch.source(), branch.job(), branch.grid())) f.allow(Action.PATTERN);
        }
        if (s.tab == Tab.ACTIONS) {
            if (s.meter && FaultTargets.near(p, m)) f.allow(Action.CONTROL);
            if (AssemblyManagerNetwork.isHolding(p)) f.allow(Action.TRAVEL);
            f.label("note", tr("location", d.site.dimension(), m.getPos().getX(), m.getPos().getY(), m.getPos().getZ()));
            if (scene.link() != null && branch == null) f.row(3, tr("historical"));
            if (s.meter && (f.mask & Action.CONTROL.mask()) == 0) f.row(0, tr("near"));
            if ((f.mask & Action.TRAVEL.mask()) == 0) f.row(0, tr("manager"));
            return;
        }
        f.allow(Action.MORE);
        f.allow(Action.ACTIONS);
        f.row(0, tr("recipe", briefRecipe(scene)));
        f.row(0, tr("pair", progress(scene), FaultText.parallel(scene)));
        f.row(0, scene.material().isEmpty() ? tr("where", tr("origin." + scene.source()),
                tr("phase." + e.phase.name().toLowerCase(Locale.ROOT))) : materialLine(e));
        f.row(3, tr("first", evidence(p, e)));
        if (e.paymentKnown && com.gtl.enhancedcore.common.grid.FaultGrid.canReadBalance(p, e.balanceOwner))
            f.row(3, tr("floor", e.first.reserve(), tr(!e.paymentKnown ? "unchecked" : e.settlement ? "settlement" : "preflight")));
        else if (Double.isFinite(e.first.ae())) f.row(3, tr("ae", e.first.ae()));
        else if (e.fault()) f.row(0, tr("confirmed", time(e.lastAt, scene.zoneSeconds()), e.attempts));
        else f.row(0, tr("instant", when(e)));
        f.row(e.open() ? 2 : e.outcome == End.RECOVERED ? 1 : 0, tr("pair", state(e.outcome), e.open() ?
                tr("elapsed", e.ticks(book.clock), e.elapsed(book.clock)) : proof(e)));
    }

    private static DiagnosticQuery machine(FaultSession s, ServerPlayer p, MetaMachine m) {
        return new DiagnosticQuery(p, DiagnosticQuery.Source.METER, s.token(), s.revision(), null, 0,
                null, null, null, m, null, 0, null, book.clock.now - 60_000, book.clock.now);
    }
    private static void parallel(FaultSession s, Frame f, ServerPlayer p, MetaMachine m, Device d) {
        var e = s.event(d);
        var b = e == null ? null : FaultHistoryAccess.branch(p, m, e);
        if (s.incident > 0 && (b == null || b.job() == null || b.ended() || e.scene.batch() <= 0)) {
            f.label("title", tr("parallel_batch"));
            f.label("note", tr(b != null && b.ended() ? "finished" : "historical"));
            if (e != null) f.row(0, tr("first", FaultText.parallel(e.scene)));
            return;
        }
        var q = b == null ? machine(s, p, m) : b.query(p, m, e, s.token(), s.revision());
        var data = ParallelCheckAccess.page(q, s.extra, ROWS);
        f.label("title", tr(b == null ? "parallel_min" : "parallel_batch"));
        if (data.rows().isEmpty()) {
            f.label("note", tr(b == null ? "parallel_pending" : "batch_expired"));
            if (e != null) f.row(0, tr("first", FaultText.parallel(e.scene)));
        }
        else {
            f.label("note", b != null ? tr("batch", e.scene.batch()) : tr("measure_basis"));
            for (var row : data.rows()) f.row(0, row);
        }
        f.data.putBoolean("clipped", data.partial());
        f.data.putInt("page", 1 + s.extra / ROWS);
        if (s.extra > 0) f.allow(Action.PREV);
        if (data.next() >= 0 && data.next() < 128) f.allow(Action.NEXT);
    }
}

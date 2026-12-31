package com.gtl.enhancedcore.common.parallelcheck;

import static com.gtl.enhancedcore.common.parallelcheck.ParallelDecision.*;
import static com.gtl.enhancedcore.common.parallelcheck.ParallelPanel.*;
import static com.gtl.enhancedcore.common.parallelcheck.ParallelText.*;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import com.gtl.enhancedcore.common.materialtrace.MaterialTraceAccess;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Server-owned navigation. Each row refers to a task, never to a mutable list index or CPU number. */
final class ParallelSheets {
    // A line is an immutable entry of one confirmed ADD batch, never a permanent thread id.
    private record Focus(UUID task, long batch, int line) {}
    private int mode = BATCH, page, previousPage, evidencePage, buttons;
    private long reference, fault;
    private UUID selected;
    private Focus issued, pin, offeredLast;
    private List<Focus> choices = List.of();
    private final ArrayList<Focus> offered = new ArrayList<>();
    private WeakReference<AEKey> material;
    private final List<WeakReference<AEKey>> ingredients = new ArrayList<>(ROWS);
    private int origin = BATCH;
    private boolean initial = true, locate;
    boolean changedTarget;
    private Component message;
    private long messageUntil;
    private final List<Row> rows = new ArrayList<>(ROWS);
    private boolean more;

    static Frame unavailable(String key) {
        return new Frame(BATCH, 0, false, 0, null, List.of(new Row(NOTE, tr(key), null, null, 0, null)));
    }
    private void message(String why) {
        message = tr(why);
        messageUntil = System.currentTimeMillis() + 3500;
    }
    private static Focus ref(ParallelRecord r) { return r == null ? null : new Focus(r.task, r.batch, -1); }
    private static boolean visible(ServerPlayer p, MetaMachine m, ParallelRecord r) {
        if (r == null) return false;
        if (r.mode == Mode.ORDINARY) return true;
        var b = r.buffer.get();
        var j = r.job.get();
        if (b == null) return false;
        var grid = b.getGrid();
        if (!r.live() && r.link != null) {
            var t = r.link;
            return grid != null && r.generation > 0 && MaterialTraceAccess.generation(grid) == r.generation
                    && FaultTargets.retained(p, m, b, grid, t.machine(), t.buffer(), t.order(), t.plan(), t.dispatch(), null);
        }
        if (j == null || !r.task.equals(j.id) || !ParallelTrace.same(r.link, j)) return false;
        if (r.link == null && grid == null)
            return ParallelTrace.allowed(p, b) && com.gtl.enhancedcore.common.recipe.iv.IvBuffers.controller(b) == m;
        return grid != null && r.generation > 0 && MaterialTraceAccess.generation(grid) == r.generation
                && ParallelTrace.valid(p, m, b, j, grid);
    }
    private DiagnosticQuery query(ServerPlayer p, MetaMachine m, long id, int rev, ParallelRecord r) {
        if (r == null || r.buffer == null || r.buffer.get() == null || r.generation <= 0) return null;
        var grid = r.buffer.get().getGrid();
        if (grid == null) return null;
        var t = r.link;
        return new DiagnosticQuery(p, DiagnosticQuery.Source.PARALLEL, id, rev, grid, r.generation, t == null ? null : t.order(),
                t == null ? null : t.plan(), t == null ? null : t.dispatch(), m, r.task, r.batch, null, 0, 0);
    }
    private void navigate(int action, ServerPlayer p, MetaMachine m, ParallelSignals s, long id, int rev) {
        if (action == 0) return;
        message = null;
        if (action == PREV || action == NEXT) { page = Math.clamp(page + (action == NEXT ? 1 : -1), 0, ParallelDirectory.MAX_PAGE); locate = false; return; }
        if (action == BATCH || action == THREADS || action == RECENT) {
            page = 0; mode = action; pin = null; reference = 0; origin = BATCH;
            if (action == THREADS && selected == null && issued != null) selected = issued.task;
            locate = action == THREADS && selected != null;
            return;
        }
        if (action == BACK) {
            if (mode == HISTORY) { mode = DETAIL; page = evidencePage; }
            else if (mode == DETAIL) { mode = origin; page = origin == THREADS ? previousPage : 0; pin = null; reference = 0; }
            else { mode = BATCH; pin = null; page = 0; selected = ParallelTrace.remoteTask(p, m); }
            return;
        }
        if (action == LIVE) { mode = DETAIL; page = 0; pin = null; reference = 0; return; }
        if (action >= PICK && mode == THREADS) {
            int i = action - PICK;
            if (i >= choices.size()) return;
            var target = choices.get(i);
            var r = ParallelCheckAccess.select(s, target.task, target.batch);
            if (!visible(p, m, r)) { message("expired"); return; }
            selected = r.task;
            pin = target; origin = THREADS; previousPage = page; page = 0; mode = DETAIL; reference = 0;
            return;
        }
        var target = action == LAST ? offeredLast : issued;
        var r = target == null ? null : ParallelCheckAccess.select(s, target.task, target.batch);
        if (!visible(p, m, r)) { message("expired"); return; }
        if (action == DETAIL || action == LAST) {
            origin = BATCH; selected = r.task; pin = ref(r);
            mode = DETAIL; page = 0; reference = 0; return;
        }
        if (action >= LOWER && action <= DEFAULT) {
            long current = target(r, reference);
            reference = action == DEFAULT ? 0 : action == LOWER ? Math.max(1, current / 2)
                    : current > Long.MAX_VALUE / 2 ? Long.MAX_VALUE : current * 2;
            return;
        }
        var q = query(p, m, id, rev, r);
        if (q == null || !p.containerMenu.getCarried().isEmpty()) { message("expired"); return; }
        if (action == ORDER && r.link != null) {
            if (FaultTargets.ended(q.order(), q.plan())) message("ended");
            else if (!MaterialOrders.live(q.grid(), q.order(), q.plan())) message("unconfirmed");
            else if (!MaterialOrders.open(p, q.grid(), q.order(), q.plan(), null)) message("no_access");
        } else if (!r.live()) {
            message("expired");
        } else if (action == PATTERN) {
            if (!FaultTargets.pattern(p, m, r.buffer.get(), r.job.get(), q.grid(), r.slot)) message("no_pattern");
        } else if (action == FAULT) {
            if (fault == 0 || FaultHistoryAccess.detail(q, fault).isEmpty()) { message("expired"); return; }
            if (mode != DETAIL) { pin = ref(r); selected = r.task; origin = BATCH; }
            evidencePage = page; mode = HISTORY; page = 0;
        } else if (action == MATERIAL || action >= PICK && mode == DETAIL) {
            if (action >= PICK && action - PICK >= ingredients.size()) { message("expired"); return; }
            var key = action >= PICK ? ingredients.get(action - PICK).get() : material == null ? null : material.get();
            var j = r.job.get();
            if (key == null || j == null || !ParallelTrace.relates(j, key) && r.materials.stream().noneMatch(row -> key.equals(row.key())))
                message("expired");
            else if (!MaterialTraceAccess.open(p, q.grid(), key)) message("no_access");
        }
    }

    Frame make(ServerPlayer p, MetaMachine m, long id, int rev, int action) {
        var s = ParallelSignals.forView(m);
        if (s == ParallelSignals.NONE) return unavailable("unavailable");
        if (s.mode == Mode.ORDINARY) s.primary = OrdinaryParallel.sample(s, p.server.getTickCount());
        if (initial) { initial = false; selected = ParallelTrace.remoteTask(p, m); }
        var old = issued;
        var oldLast = offeredLast;
        var previous = choices;
        var oldMaterial = material == null ? null : material.get();
        var priorKeys = ingredients.isEmpty() ? List.<WeakReference<AEKey>>of() : List.copyOf(ingredients);
        long oldFault = fault;
        navigate(action, p, m, s, id, rev);
        if (mode == RECENT || mode == DETAIL) ParallelSignals.subscribe(m, false);
        if (s.count > ParallelSignals.LIVE && selected != null) s.directory().target(selected, p.server.getTickCount());
        issued = offeredLast = null; offered.clear(); ingredients.clear(); rows.clear(); buttons = 0; more = false; material = null;
        if (mode != HISTORY) fault = 0;
        Component status = null;
        var r = pin != null ? ParallelCheckAccess.select(s, pin.task, pin.batch)
                : selected != null ? ParallelCheckAccess.select(s, selected, 0) : s.current;
        if (mode == RECENT) {
            paginate(recentRows(s));
            if (s.window != null) status = tr("length", s.window.observed());
        } else if (mode == THREADS) {
            threads(s, m, p, r);
            if (s.round.at > 0) status = tr("round", n(s.round.number), clock(s.round.at));
        } else if (r == null && s.mode == Mode.ORDINARY && !s.dt3.isEmpty()) {
            row(TITLE, tr("furnaces", number(s.wideActual, s.actual)), null, 0);
            ordinaryRows(s.dt3);
        } else if (r == null && s.count == 0 && pin == null && mode == BATCH) {
            row(TITLE, reason(s.paused ? Reason.PAUSED : Reason.IDLE), null, 0);
            var b = s.lastStart;
            if (b != null && (selected == null || selected.equals(b.task)) && visible(p, m, b)) {
                offeredLast = ref(b);
                row(NOTE, tr("previous", number(b.bounds.actual), clock(b.at)), null, LAST);
                if (b.link != null && FaultTargets.ended(b.link.order(), b.link.plan())) row(NOTE, tr("ended"), null, 0);
            }
            row(TEXT, tr("observe_hint"), null, RECENT);
        } else if (!visible(p, m, r)) {
            row(NOTE, tr(r == null ? s.partial && pin == null ? "partial" : "expired" : "denied"), null, 0);
            row(TIP, tr("list"), null, THREADS);
            if (pin != null && selected != null) buttons |= 1 << LIVE;
        } else {
            issued = ref(r);
            var q = query(p, m, id, rev, r);
            boolean past = !r.live();
            if (mode == HISTORY) paginate(q == null ? List.of() : FaultHistoryAccess.detail(q, fault));
            else if (mode == DETAIL && pin != null && pin.line >= 0 && r.mode == Mode.ORDINARY) {
                ordinaryDetail(r, pin.line);
            } else {
                if (mode == DETAIL) {
                    detail(p, r, q != null);
                    if (!r.materials.isEmpty() || r.confirmedUnitEUt > 0) {
                        buttons |= (1 << LOWER) | (1 << HIGHER) | (1 << DEFAULT);
                        status = tr("reference", n(target(r, reference)));
                    }
                    if (pin != null && s.jobs.containsKey(r.task)) buttons |= 1 << LIVE;
                } else home(s, r);
                if (q != null && past && r.link != null) {
                    if (FaultTargets.ended(q.order(), q.plan())) status = tr("ended");
                    else if (MaterialOrders.live(q.grid(), q.order(), q.plan())) buttons |= 1 << ORDER;
                } else if (q != null && !past) links(p, q, r);
            }
            if (status == null) status = tr(past || r.stage == Stage.OUTPUT ? "past" : "timestamp", clock(r.at));
        }
        if (s.partial && rows.size() < ROWS && mode != RECENT) row(NOTE, tr("partial"), null, 0);
        if (message != null && messageUntil > System.currentTimeMillis()) status = message;
        choices = List.copyOf(offered);
        changedTarget = !Objects.equals(issued, old) || !Objects.equals(oldLast, offeredLast) || !previous.equals(choices) || oldFault != fault
                || !Objects.equals(oldMaterial, material == null ? null : material.get());
        if (priorKeys.size() != ingredients.size()) changedTarget = true;
        for (int i = 0; !changedTarget && i < ingredients.size(); i++)
            if (!Objects.equals(ingredients.get(i).get(), priorKeys.get(i).get())) changedTarget = true;
        return new Frame(mode, page, more, buttons, status, List.copyOf(rows));
    }
    private void links(ServerPlayer p, DiagnosticQuery q, ParallelRecord r) {
        if (r.link != null) {
            buttons |= 1 << ORDER;
            if (r.slot >= 0 && FaultTargets.near(p, r.buffer.get())) buttons |= 1 << PATTERN;
        }
        var limiting = r.limiting();
        var j = r.job.get();
        AEKey key = limiting == null ? null : limiting.key();
        if (key == null && mode == DETAIL && j != null && r.link != null) {
            key = ParallelTrace.product(j);
        }
        if (key != null) { material = new WeakReference<>(key); buttons |= 1 << MATERIAL; }
        // A known start with no blocked tick has no run incident to look up. Keep the marker
        // after recovery. Restored batches can have earlier incidents and must still be checked.
        if (mode == DETAIL && (r.stage != Stage.RUNNING || r.start == null || r.interrupted)
                || r.stage == Stage.REJECTED || r.stage == Stage.BLOCKED || r.stage == Stage.OUTPUT) {
            var issue = FaultHistoryAccess.summary(q);
            if (issue != null) { fault = issue.id(); buttons |= 1 << FAULT; }
        }
    }
    private void row(int role, Component text, Component right, int action) {
        if (rows.size() < ROWS) rows.add(new Row(role, text, right, null, action, null));
    }
    private void detail(ServerPlayer player, ParallelRecord r, boolean linked) {
        var pageRows = evidence(player, r, reference, page * ROWS, ROWS);
        if (page > 0 && pageRows.entries.isEmpty()) {
            page = Math.max(0, (pageRows.size - 1) / ROWS);
            pageRows = evidence(player, r, reference, page * ROWS, ROWS);
        }
        more = pageRows.more();
        for (int i = 0; i < pageRows.entries.size(); i++) {
            var text = pageRows.entries.get(i);
            var key = pageRows.materials[i];
            if (linked && key != null) {
                row(LINK, text, null, PICK + ingredients.size());
                ingredients.add(new WeakReference<>(key));
            } else row(i == 0 && page == 0 ? TITLE : TEXT, text, null, 0);
        }
    }
    private void paginate(List<Component> all) {
        if (all.isEmpty()) { page = 0; row(NOTE, tr("expired"), null, 0); return; }
        page = Math.min(page, (all.size() - 1) / ROWS);
        int start = page * ROWS;
        more = start + ROWS < all.size();
        for (int n = start; n < Math.min(all.size(), start + ROWS); n++)
            row(n == 0 ? TITLE : TEXT, all.get(n), null, 0);
    }
    private void home(ParallelSignals s, ParallelRecord r) {
        var b = r.bounds;
        row(TITLE, s.paused ? tr("paused", number(b.actual)) : headline(r), null, DETAIL);
        row(TEXT, summary(r), null, 0);
        if (s.paused) { row(TIP, tip(s, null), null, DETAIL); return; }
        if (r.reason == Reason.MATERIAL && r.limiting() != null)
            row(LINK, gap(r.limiting(), target(r, reference)), null, DETAIL);
        else if (r.reason == Reason.SHARE_TASKS || r.reason == Reason.SHARE_ORDERS)
            row(TEXT, tr(r.reason == Reason.SHARE_ORDERS ? "share_orders" : "share_tasks", b.competitors, number(b.grant)), null, 0);
        else if (r.stage == Stage.REJECTED && b.grant > 0)
            row(NOTE, tr("not_started", n(b.grant)), null, DETAIL);
        else if (r.duration > 0)
            row(TEXT, r.totalCwu >= 0 ? tr("cwu", number(r.cwu), n(r.totalCwu)) : tr("progress", n(r.elapsed), n(r.duration)), null, 0);
        if (b.companion(r.start == null ? r.reason : r.start) != null) row(LINK, tr("companion"), null, DETAIL);
        int destination = switch (r.reason) {
            case SHARE_TASKS, SHARE_ORDERS, THREADS, CAPACITY, ROTATION -> THREADS;
            case MATERIAL -> r.limiting() != null && r.limiting().key() != null && r.generation > 0 ? MATERIAL : DETAIL;
            default -> DETAIL;
        };
        row(TIP, tip(s, r), null, destination);
        if (s.lastStart != null && s.lastStart != r && b.actual < 0 && s.lastStart.task.equals(r.task)) {
            offeredLast = ref(s.lastStart);
            row(NOTE, tr("previous", number(s.lastStart.bounds.actual), clock(s.lastStart.at)), null, LAST);
        }
    }
    private static Component category(ParallelRecord.Line line) {
        var type = line.type();
        return type == null ? Component.literal(line.recipe().getPath())
                : Component.translatableWithFallback(type.getNamespace() + "." + type.getPath(), type.getPath());
    }
    private void ordinaryDetail(ParallelRecord r, int index) {
        if (index >= r.lines.size()) { row(NOTE, tr("expired"), null, 0); return; }
        var line = r.lines.get(index);
        row(TITLE, category(line), tr("actual", number(line.actual())), 0);
        row(TEXT, tr("recipe", line.recipe().toString()), null, 0);
        if (line.wanted() >= 0) row(TEXT, tr("line", number(line.wanted()), number(line.actual())), null, 0);
        row(TEXT, tr("mode.ordinary"), null, 0);
        row(TEXT, tr("basic", number(r.bounds.actual), number(r.threads)), null, 0);
        if (r.batch > 0) row(TEXT, tr("batch", Long.toString(r.batch), clock(r.at)), null, 0);
    }
    private void ordinaryRows(List<ParallelRecord.Line> list) {
        for (var line : list) row(TEXT, category(line), tr("actual", number(line.actual())), 0);
    }
    private void threads(ParallelSignals s, MetaMachine m, ServerPlayer p, ParallelRecord selectedRow) {
        if (s.mode == Mode.ORDINARY) {
            row(TITLE, tr("basic", number(s.wideActual, s.actual), number(s.running)), null, 0);
            if (!s.dt3.isEmpty()) ordinaryRows(s.dt3);
            else if (s.ordinary != null && !s.ordinary.lines.isEmpty()) {
                var batch = s.ordinary;
                int size = batch.lines.size();
                page = Math.min(page, (size - 1) / 5); int start = page * 5;
                more = size > start + 5;
                for (int i = start; i < Math.min(start + 5, size); i++) {
                    var line = batch.lines.get(i);
                    var name = tr("job", i < 9 ? "0" + (i + 1) : Integer.toString(i + 1), category(line));
                    var state = s.paused ? "paused" : batch.stage == Stage.BLOCKED ? "blocked" : "running";
                    var icon = line.type() != null && line.type().toString().length() <= 184 ? line.type() : null;
                    rows.add(new Row(icon == null ? JOB : ADMISSION, name, tr("state." + state, number(line.actual())),
                            tr("recipe", line.recipe().toString()), PICK + offered.size(), icon));
                    offered.add(new Focus(batch.task, batch.batch, i));
                }
            } else if (s.ordinary != null) {
                row(LINK, headline(s.ordinary), null, PICK); offered.add(ref(s.ordinary));
            } else row(TEXT, reason(Reason.IDLE), null, 0);
            return;
        }
        long free = s.pool < 0 ? MISSING : Math.max(0, s.pool - s.used);
        rows.add(new Row(TITLE, tr("pool", number(s.pool), number(s.wideUsed, s.used), number(free)), null,
                tr("lanes", number(s.perLane), number(s.physicalThreads), number(s.lanes)), 0, null));
        row(TEXT, tr("threads", s.running, s.lanes, s.queued, s.output), null, 0);
        List<ParallelRecord> list;
        final int width = ParallelDirectory.ROWS;
        if (s.count > ParallelSignals.LIVE) {
            if (locate && selectedRow != null && selectedRow.rank >= 0) {
                page = Math.min(ParallelDirectory.MAX_PAGE, selectedRow.rank / width); locate = false;
            }
            page = Math.min(page, (s.count - 1) / width);
            var slice = s.directory().page(page, p.server.getTickCount());
            more = page < ParallelDirectory.MAX_PAGE && s.count > (page + 1) * width;
            if (slice == null || slice.round != s.turn) { row(NOTE, tr("loading"), null, 0); return; }
            list = new ArrayList<>(width);
            for (var task : slice.tasks) {
                var item = s.jobs.get(task);
                if (item != null && item.seen == s.turn) list.add(item);
            }
        } else {
            var sorted = new ArrayList<>(s.jobs.values());
            sorted.sort(Comparator.comparingInt(r -> r.running() ? 0 : r.stage == Stage.OUTPUT ? 2 : 1));
            if (locate && selectedRow != null) { page = Math.max(0, sorted.indexOf(selectedRow) / width); locate = false; }
            page = Math.min(page, Math.max(0, (sorted.size() - 1) / width));
            int start = page * width;
            more = sorted.size() > start + width;
            list = sorted.subList(start, Math.min(sorted.size(), start + width));
        }
        if (list.isEmpty()) row(NOTE, reason(s.partial ? Reason.UNKNOWN : Reason.IDLE), null, 0);
        for (var r : list) {
            if (!visible(p, m, r)) { row(NOTE, tr("denied"), null, 0); continue; }
            var j = r.job.get();
            AEKey product = ParallelTrace.product(j);
            if (product == null && !j.completion.isEmpty()) product = j.completion.keySet().iterator().next();
            ResourceLocation icon = product instanceof AEItemKey item ? BuiltInRegistries.ITEM.getKey(item.getItem())
                    : product instanceof AEFluidKey fluid ? BuiltInRegistries.ITEM.getKey(fluid.getFluid().getBucket()) : null;
            Component name = product == null ? Component.literal(r.recipe.getPath()) : product.getDisplayName();
            var state = s.paused ? "paused" : r.stage == Stage.OUTPUT ? "delivery" : r.stage == Stage.BLOCKED
                    ? "blocked" : r.running() ? "running" : "queued";
            Component value = r.running() ? number(r.occupancy) : Component.literal("—");
            var label = tr("job", r.ordinal < 10 ? "0" + r.ordinal : Integer.toString(r.ordinal), name);
            rows.add(new Row(r == selectedRow ? SELECTED : JOB, label, tr("state." + state, value),
                    headline(r), PICK + offered.size(), icon));
            offered.add(ref(r));
        }
    }
}

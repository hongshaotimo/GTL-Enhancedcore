package com.gtl.enhancedcore.common.materialtrace;

import appeng.api.networking.IGrid;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.ordertrace.*;
import com.gtl.enhancedcore.common.productiondiag.DiagnosticQuery;
import com.gtl.enhancedcore.common.parallelcheck.ParallelCheckAccess;
import com.gtl.enhancedcore.common.faulthistory.FaultHistoryAccess;
import java.math.BigInteger;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static com.gtl.enhancedcore.common.materialtrace.MaterialView.*;
import static com.gtl.enhancedcore.common.materialtrace.MaterialHistory.Kind.*;

/** Builds just the currently authorized page. Actions stay on the server, scoped to its revision. */
final class MaterialDetails {
    enum To { TARGET, ORDER, CONTROL, PATTERN, TRAVEL, PARALLEL, FAULTS, DETAIL, RANK, CHOOSE, REMOVE, PREF, SAVED, SOURCES }
    record Link(To to, MaterialSource source, long number) {
        Link(To to, MaterialSource source) { this(to, source, 0); }
    }
    record Line(Row row, Link link) {}
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final List<String> PRIORITY = List.of("held", "ready", "refund_due", "product_due", "leftover_due",
            "paid", "fixed", "condition", "waiting", "planned", "task", "provider", "transit", "order");
    private final MaterialSessions.Session s;
    private final ServerPlayer p;
    private final MaterialTracker.Target target;
    private final IGrid grid;
    private final AEKey key;
    private final long now, until;
    private final List<Line> lines = new ArrayList<>();
    private Component title = tr("confirmed"), note = tr("coverage");
    private boolean partial, more;
    private int start;
    // Valid only for this invocation, this viewer and this grid. Hundreds of batches on the
    // same physical machine and buffer need just one pair of world/claim lookups.
    private final IdentityHashMap<Object,IdentityHashMap<Object,Boolean>> visible = new IdentityHashMap<>();
    private int checked;
    private boolean authorized(MaterialSource source) {
        if (source == null) return false;
        if (source.type == MaterialSource.Type.CPU || source == MaterialSource.PLAYER || source == MaterialSource.OTHER) return true;
        var owner = source.owner();
        var buffer = source.task == null ? null : source.buffer();
        if (owner == null || source.task != null && buffer == null) return false;
        var group = visible.get(owner);
        if (group != null) {
            var allowed = group.get(buffer);
            if (allowed != null) return allowed;
        }
        if (checked >= 64 || checked >= 8 && (checked & 7) == 0 && System.nanoTime() >= until) {
            partial = true;
            return false;
        }
        checked++;
        boolean answer = MaterialFacts.visible(p, grid, source);
        if (group == null) visible.put(owner, group = new IdentityHashMap<>());
        group.put(buffer, answer);
        return answer;
    }
    private final MaterialWatches user;

    MaterialDetails(MaterialSessions.Session session, long now, long until) {
        s = session;
        p = s.player;
        target = s.target;
        grid = target == null ? null : target.net.grid.get();
        key = s.key;
        this.now = now;
        this.until = until;
        user = MaterialWatches.get(p);
        start = s.offset;
    }
    static long batch(Object machine, com.gtl.enhancedcore.common.recipe.iv.IvJob task) {
        try { return ParallelCheckAccess.batch(machine, task); } catch (RuntimeException ignored) { return 0; }
    }
    static Component amount(AEKey key, Object n) {
        if (n == null) return Component.literal("—");
        String display = n.toString();
        if (display.length() > 3 && display.length() <= 22 && n instanceof Number) {
            var grouped = new StringBuilder(display);
            for (int i = display.length() - 3; i > (display.charAt(0) == '-' ? 1 : 0); i -= 3) grouped.insert(i, ',');
            display = grouped.toString();
        }
        return tr(key instanceof AEFluidKey ? "mb" : "pieces", display);
    }
    private static String time(long millis) { return CLOCK.format(Instant.ofEpochMilli(millis)); }
    private void row(Component label, Object n, Component detail, Link link) {
        if (lines.size() >= 512) { partial = true; return; }
        lines.add(new Line(new Row(label, n == null ? "" : n.toString(), detail == null ? Component.empty() : detail, link != null), link));
    }
    private void text(Component label) { row(label, null, null, null); }
    private void link(Component label, To to, MaterialSource source) { row(label, null, null, new Link(to, source)); }
    private boolean relevant(MaterialSource source) {
        if (!s.scoped) return true;
        if (s.order == null || !s.order.equals(source.order) || !Objects.equals(s.plan, source.plan)) return false;
        // A CPU is the upstream owner. Downstream records must match every selected identity.
        return source.type == MaterialSource.Type.CPU || (s.dispatch == null || s.dispatch.equals(source.dispatch))
                && (s.task == null || s.task.equals(source.task));
    }
    private Link inspect(MaterialSource source) {
        if (!authorized(source)) return null;
        if (s.scoped && source.type == MaterialSource.Type.CPU && Objects.equals(source.order, s.order)
                && Objects.equals(source.plan, s.plan)) return null;
        return source.order != null && source.plan != null || source.task != null || source.recipe != null
                ? new Link(source.type == MaterialSource.Type.CPU ? To.ORDER : To.TARGET, source) : null;
    }
    private void holdings() {
        var view = MaterialFacts.collect(p, grid, key, s.scoped ? s.order : null, s.scoped ? s.plan : null,
                s.scoped ? s.dispatch : null, s.scoped ? s.task : null, s.number, until);
        partial = view.partial();
        Map<String,BigInteger> totals = new HashMap<>();
        var rows = new ArrayList<>(view.rows());
        for (var f : rows) if (f.count() != null) totals.merge(f.role(), f.count(), BigInteger::add);
        rows.sort(Comparator.comparingInt(r -> PRIORITY.indexOf(r.role())));
        if (rows.isEmpty()) title = tr(s.preview ? "preview" : target.stock() == 0
                && grid.getCraftingService().isCraftable(key) ? "craftable" : "no_holding");
        else {
            var first = rows.getFirst();
            title = first.count() == null ? tr(first.role()) : tr("category", tr(first.role()), amount(key, totals.get(first.role())));
            var parts = new ArrayList<Component>();
            for (var role : PRIORITY) if (totals.containsKey(role) && !role.equals(first.role()))
                parts.add(tr("category", tr(role), amount(key, totals.get(role))));
            if (!parts.isEmpty()) note = Component.empty().append(parts.getFirst()).append(parts.size() > 1
                    ? Component.literal("   ").append(parts.get(1)) : Component.empty());
        }
        if (view.next() != 0 || s.number != 0) {
            title = rows.isEmpty() ? tr("partial") : tr("portion", title);
            note = tr("segment", time(now));
        }
        if (s.scoped && s.order != null) {
            if (!MaterialOrders.live(grid, s.order, s.plan)) title = tr(MaterialOrders.ended(s.order, s.plan) ? "ended" : "order_unknown");
            else if ((s.source != null || s.trace == 0) && s.number == 0 && view.next() == 0)
                note = tr("id", tr("order"), s.order.toString().substring(0, 8));
        }
        // Two machines may use identical localized names. The badge is a short display hint
        // from the real dispatch, producer or task UUID. Navigation always uses the full server-side source.
        var names = new HashSet<Component>();
        var repeated = new HashSet<Component>();
        for (var f : rows) if (f.source().task != null && !names.add(f.label())) repeated.add(f.label());
        for (var f : rows) {
            var name = f.label();
            if (f.source().task != null && repeated.contains(name)) {
                var src = f.source();
                var badge = src.dispatch != null ? src.dispatch : src.producer != null ? src.producer : src.task;
                name = tr("pair", "#" + badge.toString().substring(0, 5), name);
            }
            var label = tr("pair", tr(f.role()), name);
            row(label, f.count(), f.proof(), inspect(f.source()));
        }
        if (s.scoped) {
            // This is historical handoff evidence, not a further current balance.
            var shown = new HashSet<MaterialJobs.Entry>();
            for (var f : rows) {
                var src = f.source();
                if (src.task == null || !authorized(src)) continue;
                var e = MaterialJobs.source(src);
                if (e == null || !shown.add(e)) continue;
                var accepted = e.accepted.get(key);
                if (accepted != null) row(tr("pair", tr("accepted"), f.label()), accepted,
                        tr("input_hint").append("\n").append(proof(src)), inspect(src));
            }
        }
        for (var role : PRIORITY) if (totals.containsKey(role) && rows.stream().filter(r -> r.role().equals(role)).count() > 1)
            row(tr("total", tr(role)), totals.get(role), tr("coverage"), null);
        var watch = user.trail(target);
        if (s.number == 0 && watch != null && (watch.results == null || !watch.results.isEmpty())
                && watch.first != null && watch.first.sequence > 0 && watch.first.time < watch.end
                && relevant(watch.first.source)) {
            var src = watch.first.source;
            row(tr("last_hit", time(watch.first.time)), watch.first.amount, MaterialFacts.origin(p, grid, src), inspect(src));
        }
        if (view.next() > 0) row(tr("more_sources"), null, tr("segment", time(now)), new Link(To.SOURCES, null, view.next()));
        if (s.number != 0) row(tr("first_sources"), null, tr("segment", time(now)), new Link(To.SOURCES, null, 0));
        if (partial) text(tr("partial"));
    }
    /** Local to one authorized machine and key. Recipe identity alone can never merge two jobs. */
    private record Work(MaterialSource.Type type, Object buffer, UUID order, UUID plan, UUID dispatch,
                        UUID task, UUID producer, UUID rule, net.minecraft.resources.ResourceLocation recipe, int slot) {
        Work(MaterialSource s) {
            this(s.type, s.buffer(), s.order, s.plan, s.dispatch, s.task, s.producer, s.rule, s.recipe, s.slot);
        }
    }
    private static final class Contribution {
        final MaterialSource source;
        BigInteger amount = BigInteger.ZERO;
        long last;
        int batches;
        Contribution(MaterialSource s) { source = s; }
        void add(MaterialHistory.Line<MaterialSource> line) {
            batches++;
            amount = amount.add(line.count());
            last = Math.max(last, line.last());
        }
    }
    private List<Contribution> rank(MaterialHistory.Totals<MaterialSource> totals, MaterialHistory.Kind kind, Object only) {
        var groups = new LinkedHashMap<Object,Contribution>();
        var work = only != null && s.batchList() ? new Work(s.source) : null;
        for (var line : totals.sources()) {
            var source = line.source();
            if (line.kind() != kind || !relevant(source)) continue;
            Object host = source.owner();
            if (only != null && host != only) continue;
            if (host == null || !authorized(source)) {
                partial = true;
                continue;
            }
            Object group = host;
            if (only != null) {
                var identity = new Work(source);
                if (work != null && !work.equals(identity)) continue;
                group = work == null ? identity : source;
            }
            groups.computeIfAbsent(group, k -> new Contribution(source)).add(line);
        }
        var sorted = new ArrayList<>(groups.values());
        if (work != null) sorted.sort(Comparator.comparingLong((Contribution c) -> c.last).reversed());
        else sorted.sort(Comparator.comparing((Contribution c) -> c.amount).reversed());
        return sorted;
    }
    private BigInteger sum(List<Contribution> rows) {
        BigInteger total = BigInteger.ZERO;
        for (var r : rows) total = total.add(r.amount);
        return total;
    }
    private void leaders(List<Contribution> entries, MaterialHistory.Kind kind, BigInteger total, boolean detail) {
        if (total.signum() <= 0) return;
        BigInteger other = total;
        int from = 0, limit = Math.min(3, entries.size());
        if (detail) {
            if (s.offset >= entries.size()) s.offset = 0;
            from = s.offset;
            start = 0;
            limit = Math.min(entries.size(), from + s.pageSize);
            more = limit < entries.size();
        }
        for (int i = 0; i < from; i++) other = other.subtract(entries.get(i).amount);
        int previous = from == 0 ? 0 : MaterialHistory.percent(total.subtract(other), total);
        var heading = tr(kind == PRODUCED ? "produced" : "consumed");
        for (int i = from; i < limit; i++) {
            var row = entries.get(i);
            var src = row.source;
            other = other.subtract(row.amount);
            int through = MaterialHistory.percent(total.subtract(other), total);
            boolean breakdown = detail && s.source != null;
            boolean several = breakdown && row.batches > 1;
            var name = breakdown && src.recipe != null ? Component.literal(src.recipe.toString()) : MaterialFacts.origin(p, grid, src);
            if (s.batchList()) {
                // A batch is a sample, not a second machine ranking. Equal counts should
                // read alike even if the rounded percentages for an entire list would differ.
                String full = Long.toString(src.batch);
                String shortId = full.length() > 7 ? "…" + full.substring(full.length() - 6) : full;
                var evidence = tr("id", tr("batch"), full);
                if (src.task != null) evidence.append("\n").append(tr("id", tr("task"), src.task.toString()));
                row(tr("batch_time", time(row.last), shortId), row.amount, evidence, inspect(src));
                continue;
            }
            if (several) name = tr("work_batches", row.batches, name);
            var label = tr("share", heading, Integer.toString(through - previous), name);
            previous = through;
            // A group spans multiple batches. Its first batch is not proof for all contributions.
            var evidence = breakdown ? proof(src, !several) : note;
            var action = !breakdown || several ? new Link(To.RANK, src, kind.ordinal()) : inspect(src);
            row(label, row.amount, tr("recent", time(row.last), evidence), action);
        }
        if (!detail && other.signum() > 0)
            row(tr("share", heading, Integer.toString(100 - previous), tr("other_known")),
                    other, tr("coverage"), new Link(To.RANK, null, kind.ordinal()));
    }
    private void flow() {
        var totals = target.history.totals(s.window, now, until);
        partial = totals.partial() || target.partial;
        long seconds = Math.max(0, now - totals.since()) / 1000;
        note = tr("interval", time(totals.since()), seconds, totals.precision());
        if (s.tab == Tab.RANK) {
            var kind = s.number == PRODUCED.ordinal() ? PRODUCED : CONSUMED;
            if (s.source != null && !MaterialFacts.visible(p, grid, s.source)) { title = tr("expired"); return; }
            var entries = rank(totals, kind, s.source == null ? null : s.source.owner());
            if (s.source == null) entries = entries.subList(Math.min(3, entries.size()), entries.size());
            title = s.source == null ? tr("other_known") : MaterialFacts.origin(p, grid, s.source);
            leaders(entries, kind, sum(entries), true);
            if (partial) note = tr("pair", tr("partial"), note);
            return;
        }
        var made = rank(totals, PRODUCED, null);
        var used = rank(totals, CONSUMED, null);
        var produced = sum(made);
        var consumed = sum(used);
        boolean both = !made.isEmpty() && !used.isEmpty();
        title = both ? tr("balance", amount(key, produced.subtract(consumed)))
                : !made.isEmpty() ? tr("category", tr("produced"), amount(key, produced))
                : !used.isEmpty() ? tr("category", tr("consumed"), amount(key, consumed)) : tr("limited_flow");
        if (produced.signum() > 0) row(tr("produced"), produced, note, null);
        if (consumed.signum() > 0) row(tr("consumed"), consumed, note, null);
        if (!s.scoped) {
            row(tr("in"), totals.in(), note, null);
            row(tr("out"), totals.out(), note, null);
            var change = target.trend.delta(totals.since(), target.stock());
            if (change != null && !target.virtual()) row(tr("change"), change, tr("change_hint"), null);
            if (made.isEmpty() && used.isEmpty()) {
                var net = totals.in().subtract(totals.out());
                title = tr(net.signum() < 0 ? "me_loss" : "me_net", amount(key, net.abs()));
            }
        }
        leaders(made, PRODUCED, produced, false);
        leaders(used, CONSUMED, consumed, false);
        if (!s.scoped) {
            // Never derive an inaccessible source's withdrawals from the visible subtotal.
            BigInteger unknown = BigInteger.ZERO;
            var actors = new EnumMap<MaterialSource.Type,BigInteger>(MaterialSource.Type.class);
            for (var l : totals.sources()) if (l.kind() == OUT) {
                var type = l.source().type;
                if (l.source() == MaterialSource.OTHER) unknown = unknown.add(l.count());
                else if (authorized(l.source())) actors.merge(type, l.count(), BigInteger::add);
                else partial = true;
            }
            actors.forEach((type, count) -> row(tr("withdrawn", tr(type.name().toLowerCase(Locale.ROOT))), count, note, null));
            if (unknown.signum() > 0) row(tr("unattributed"), unknown, tr("coverage"), null);
        }
        if (partial) text(tr("partial"));
    }
    private Component proof(MaterialSource source) { return proof(source, true); }
    private Component proof(MaterialSource source, boolean showBatch) {
        var text = Component.empty();
        java.util.function.BiConsumer<String,Object> fact = (id, value) -> {
            if (value == null) return;
            if (!text.getSiblings().isEmpty()) text.append("\n");
            text.append(tr("id", tr(id), value.toString()));
        };
        fact.accept("order", source.order);
        fact.accept("plan", source.plan);
        fact.accept("dispatch", source.dispatch);
        if (source.slot >= 0) fact.accept("pattern_slot", source.slot + 1);
        fact.accept("passive", source.rule);
        fact.accept("recipe", source.recipe);
        fact.accept("task", source.task);
        if (showBatch && source.batch > 0) fact.accept("batch", source.batch);
        return text;
    }
    private void trail() {
        var w = user.trail(target);
        title = tr(w == null ? "start" : w.status == null ? "tracking" : w.status);
        note = tr("network_id", Long.toHexString(target.net.generation).substring(0, Math.min(8, Long.toHexString(target.net.generation).length())));
        if (w == null) { text(tr("trail_hint")); return; }
        note = tr("limits", time(w.start), time(w.status == null ? w.end : w.stopped), note);
        var events = w.hits();
        boolean clipped = events.size() > 1 && events.get(1).sequence() > events.getFirst().sequence() + 1;
        int count = clipped ? 1 : 0;
        for (var hit : events) if (relevant(hit.source())) count++;
        if (s.offset >= count) s.offset = 0;
        start = 0;
        int index = clipped ? 1 : 0;
        if (clipped && s.offset == 0) text(tr("partial"));
        for (var hit : events) {
            var src = hit.source();
            if (!relevant(src) || index++ < s.offset) continue;
            if (lines.size() == s.pageSize) { more = true; break; }
            boolean visible = authorized(src);
            var actor = visible ? MaterialFacts.origin(p, grid, src) : tr("other");
            row(tr("pair", time(hit.time()), actor), hit.amount(),
                    visible ? proof(src) : tr("unattributed"), visible ? inspect(src) : null);
        }
        if (lines.isEmpty()) text(tr(s.scoped ? "only_order" : "trail_hint"));
    }

    private DiagnosticQuery query(MaterialSource src) {
        if (src == null || !relevant(src) || src.task == null || !(src.owner() instanceof MetaMachine m)
                || !MaterialFacts.visible(p, grid, src)) return null;
        return new DiagnosticQuery(p, s.scoped ? DiagnosticQuery.Source.ORDER : DiagnosticQuery.Source.MATERIAL, s.id, s.revision,
                grid, target.net.generation, src.order, src.plan, src.dispatch, m, src.task, src.batch, key,
                now - s.window * 60000L, now);
    }
    private void related(DiagnosticQuery q) {
        if (q == null) return;
        try {
            var parallel = ParallelCheckAccess.summary(q);
            if (parallel != null && (parallel.actual() != null || !"UNKNOWN".equals(parallel.reason())))
                link(tr("pair", tr("parallel_short"), parallel.text()), To.PARALLEL, s.source);
        } catch (RuntimeException missing) { partial = true; }
        try {
            var fault = FaultHistoryAccess.summary(q);
            if (fault != null) link(tr("pair", tr("fault_short"), fault.text()), To.FAULTS, s.source);
        } catch (RuntimeException missing) { partial = true; }
    }
    private void sibling() {
        var q = query(s.source);
        if (q == null) { title = tr("expired"); return; }
        title = s.tab == Tab.PARALLEL ? tr("parallel") : tr("faults");
        note = MaterialFacts.origin(p, grid, s.source);
        if (s.tab == Tab.PARALLEL) {
            var page = ParallelCheckAccess.page(q, s.offset, s.pageSize);
            for (var label : page.rows()) text(label);
            more = page.next() >= 0;
            partial = page.partial();
            start = 0;
        } else if (s.tab == Tab.FAULTS) {
            var page = FaultHistoryAccess.page(q, s.offset, s.pageSize);
            for (var f : page.rows()) row(f.text(), null, tr("recent", time(f.atMillis()), note), new Link(To.DETAIL, s.source, f.id()));
            more = page.next() >= 0;
            partial = page.partial();
            start = 0;
        } else for (var c : FaultHistoryAccess.detail(q, s.number)) text(c);
        if (partial) note = tr("partial");
    }
    private void detail() {
        var src = s.source;
        if (src == null || !relevant(src) || !MaterialFacts.visible(p, grid, src)) { title = tr("expired"); return; }
        title = MaterialFacts.origin(p, grid, src);
        note = tr("coverage");
        var selected = s.selectedFlow();
        var totals = target.history.forSource(s.window, now, src);
        if (selected != null) {
            // The selected historical debit/production belongs ahead of current machine actions.
            for (var line : totals.sources()) if (line.kind() == selected) {
                var role = tr(selected == PRODUCED ? "produced" : "consumed");
                row(tr("pair", role, time(line.last())), line.count(), proof(src), null);
            }
            if (lines.isEmpty()) text(tr(totals.partial() ? "partial" : "expired"));
        }
        if (src.order != null) {
            if (!MaterialOrders.live(grid, src.order, src.plan)) title = tr(MaterialOrders.ended(src.order, src.plan) ? "ended" : "order_unknown");
            else if (!s.scoped || !Objects.equals(s.order, src.order))
                link(tr("related_order"), To.ORDER, src);
            if (!s.scoped || !Objects.equals(src.order, s.order))
                row(tr("id", tr("order"), src.order.toString().substring(0, 8)), null, proof(src), null);
        }
        var job = MaterialFacts.job(src);
        var dest = MaterialOrders.resolve(p, grid, src, job);
        if (dest != null) {
            title = dest.name();
            note = dest.slot() < 0 ? dest.source() : tr("slot", dest.source(), dest.slot() + 1);
            if ((dest.actions() & TraceView.CONTROL) != 0) link(tr("control"), To.CONTROL, src);
            if ((dest.actions() & TraceView.PATTERN) != 0) link(tr(src.task == null ? "open_source" : "pattern"), To.PATTERN, src);
            if ((dest.actions() & TraceView.TRAVEL) != 0) link(tr("travel"), To.TRAVEL, src);
        }
        related(query(src));
        if (job != null) {
            var e = MaterialJobs.exact(job);
            var facts = new ArrayList<MaterialFacts.Fact>();
            if (e != null && job == e.job.get() && MaterialFacts.task(p, grid, key, e, null, src.order, src.plan, src.dispatch, facts)) {
                for (var f : facts) row(tr(f.role()), f.count(), f.proof(), null);
                if (e.accepted.containsKey(key)) row(tr("accepted"), e.accepted.get(key), tr("input_hint"), null);
                if (src.batch > 0 && e.batch == src.batch && e.lastPaid.containsKey(key))
                    row(tr("last_paid"), e.lastPaid.get(key), proof(src), null);
                else if (src.batch > 0 && e.batch != src.batch) text(tr("batch_changed"));
                if (e.paid.containsKey(key) && facts.stream().noneMatch(f -> f.role().equals("paid")))
                    row(tr("paid"), e.paid.get(key), proof(src), null);
            }
        }
        if (src.recipe != null) row(tr("id", tr("recipe"), src.recipe.toString()), null, proof(src), null);
        if (src.rule != null) {
            var output = com.gtl.enhancedcore.common.production.StockControl.ruleTarget(p, src.buffer(), src.producer, src.rule);
            if (output == null) text(tr("rule_hidden"));
            else row(tr("pair", tr("passive"), output.getDisplayName()), null, proof(src), null);
        }
        if (src.dispatch != null) row(tr("id", tr("dispatch"), src.dispatch.toString().substring(0, 8)), null,
                proof(src), null);
        if (totals.partial()) text(tr("partial"));
        for (var l : totals.sources()) if (l.kind() != selected)
            row(tr(l.kind().name().toLowerCase(Locale.ROOT)), l.count(), tr("recent", time(l.last()), proof(src)), null);
    }
    /** At most one source, and only for an unambiguous, authorized leader. */
    private void majorSource() {
        var totals = target.history.totals(10, now, until);
        if (totals.partial() || target.partial) return;
        var ranked = rank(totals, CONSUMED, null);
        boolean use = !ranked.isEmpty();
        if (!use) ranked = rank(totals, OUT, null);
        if (partial || ranked.isEmpty()) return;
        var first = ranked.getFirst();
        var src = first.source;
        if (ranked.size() > 1 && first.amount.equals(ranked.get(1).amount)) return;
        if (!use && first.amount.shiftLeft(1).compareTo(totals.out()) <= 0) return;
        row(tr(use ? "main_consumer" : "main_actor", MaterialFacts.origin(p, grid, src)), first.amount,
                tr("recent", time(first.last), tr("coverage")), use ? new Link(To.RANK, src, CONSUMED.ordinal()) : inspect(src));
    }
    private void alerts() {
        var forecast = target.trend.estimate(target.stock(), user.alertStart(target));
        title = target.virtual() ? tr("virtual") : forecast.known() ? tr("eta", forecast.minutes()) : tr(forecast.reason());
        note = tr("alert_hint");
        if (s.tab == Tab.ALERTS) {
            if (forecast.known() && !target.virtual()) {
                row(tr("decline"), forecast.perMinute(), tr("trend_hint"), null);
                // This trend is network-wide. An order-only ranking cannot explain it.
                if (!s.scoped) majorSource();
            }
            row(tr("saved_list", user.saved.size()), null, tr("reselect"), new Link(To.SAVED, null));
        } else {
            title = tr("saved_list", user.saved.size());
            note = tr("remove_hint");
            for (int i = 0; i < user.saved.size(); ++i) {
                var pref = user.saved.get(i);
                var info = tr("settings", pref.low() < 0 ? "—" : String.valueOf(pref.low()), pref.eta() < 0 ? "—" : String.valueOf(pref.eta()));
                row(tr("pair", pref.key().getDisplayName(), pref.generation() == target.net.generation ? info : tr("reselect")),
                        null, info, new Link(To.PREF, null, i));
                row(tr("remove", pref.key().getDisplayName()), null, info, new Link(To.REMOVE, null, i));
            }
        }
    }

    Data build() {
        if (s.tab == Tab.CHOOSE) {
            title = tr("select_network");
            note = tr("network_choices", s.options.size());
            for (int i = 0; i < s.options.size(); i++) {
                var route = s.options.get(i);
                row(tr("wireless", route.slot + 1), null, tr("network_id", Long.toHexString(route.generation)), new Link(To.CHOOSE, null, i));
            }
        } else switch (s.tab) {
            case HOLDINGS, ORDER -> holdings();
            case FLOW, RANK -> flow();
            case TRAIL -> trail();
            case TARGET -> detail();
            case PARALLEL, FAULTS, DETAIL -> sibling();
            case ALERTS, SAVED -> alerts();
            default -> throw new IllegalStateException();
        }
        if (start >= lines.size() && start != 0) { s.offset = start = 0; partial = true; }
        int end = Math.min(start + s.pageSize, lines.size());
        var shown = lines.subList(start, end);
        s.links = shown.stream().map(Line::link).toList();
        var pref = target == null ? null : user.pref(target);
        var watch = target == null ? null : user.trail(target);
        return new Data(key, target == null ? 0 : target.net.generation, s.tab, s.window, s.scoped, s.order != null,
                target == null ? -1 : target.stock(), target != null && target.virtual(), title,
                s.feedback == null || title.equals(tr(s.feedback)) ? note : tr(s.feedback), pref == null ? -1 : pref.low(), pref == null ? -1 : pref.eta(),
                s.offset, more || end < lines.size(), watch != null && watch.status == null, shown.stream().map(Line::row).toList());
    }
}

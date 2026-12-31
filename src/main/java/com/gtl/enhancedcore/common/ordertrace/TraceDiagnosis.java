package com.gtl.enhancedcore.common.ordertrace;

import static com.gtl.enhancedcore.common.ordertrace.TraceView.*;
import static org.gtlcore.gtlcore.integration.ae2.crafting.CraftingDispatchReason.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.stacks.*;
import appeng.me.service.CraftingService;
import com.gtl.enhancedcore.common.grid.GridInsights;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import org.cgse.core.GraphPlan;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.integration.ae2.crafting.CraftingDispatchReason;

/** One authorized view. The order book stores events, never player-specific names, actions or permissions. */
final class TraceDiagnosis {
    final TraceSessions session;
    final ServerPlayer player;
    final IGrid grid;
    final boolean detail;
    final long now = DispatchBook.now();
    final Map<Object, Issue> items = new LinkedHashMap<>();
    final Map<Object, Integer> grouped = new HashMap<>();
    final Map<Object, Set<AEKey>> affected = new HashMap<>();
    private final Map<AEKey, List<Line>> allocations = new LinkedHashMap<>();
    boolean partial, graphRejection;
    AEKey product;
    PlanTrace plan;
    private record Cause(Object source, Object reason) {}
    private record Entry(AEKey key, String type) {}

    TraceDiagnosis(TraceSessions session, boolean detail) {
        this.session = session;
        this.player = session.player;
        this.grid = session.grid;
        this.detail = detail;
    }
    TraceDiagnosis(ServerPlayer player, IGrid grid) {
        this.session = null;
        this.player = player;
        this.grid = grid;
        this.detail = false;
    }

    List<Issue> finish() {
        var result = new ArrayList<Issue>();
        items.forEach((key, issue) -> {
            int count = grouped.getOrDefault(key, 1);
            var keys = affected.getOrDefault(key, Set.of());
            if (keys.size() > MAX_LINES) partial = true;
            if (count > 1 || !keys.isEmpty()) issue = new Issue(issue.id(), issue.severity(), issue.item(),
                    count > 1 ? text("group", issue.reason(), count) : issue.reason(), issue.tip(),
                    issue.ref(), issue.actions(), issue.lines(), keys.stream().limit(MAX_LINES).toList());
            var peers = allocations.get(issue.item());
            if (detail && peers != null && peers.size() > 1 && issue.id() < 0) {
                var rows = new ArrayList<>(issue.lines());
                int insert = Math.min(4, rows.size());
                for (var other : peers) {
                    if (other.ref() == issue.ref()) continue;
                    if (insert >= MAX_LINES) { partial = true; break; }
                    rows.add(insert++, other);
                }
                if (rows.size() > MAX_LINES) partial = true;
                issue = new Issue(issue.id(), issue.severity(), issue.item(), issue.reason(), issue.tip(),
                        issue.ref(), issue.actions(), List.copyOf(rows.subList(0, Math.min(MAX_LINES, rows.size()))), issue.associated());
            }
            result.add(issue);
        });
        result.sort(Comparator.comparingInt(Issue::severity).reversed());
        return List.copyOf(result);
    }

    void add(Object identity, int severity, AEKey item, Component reason, Component tip,
             TraceTarget target, List<Line> lines) {
        if (!detail && severity == NORMAL) return;
        var old = items.get(identity);
        if (old != null) {
            grouped.merge(identity, 2, (a, b) -> a + 1);
            if (item != null && !item.equals(old.item())) affected.computeIfAbsent(identity, k -> new LinkedHashSet<>()).add(item);
            if (detail && old.lines().size() < MAX_LINES && target != null) {
                var combined = new ArrayList<>(old.lines());
                var row = source(target);
                if (combined.contains(row)) return;
                combined.add(row);
                items.put(identity, new Issue(old.id(), old.severity(), old.item(), old.reason(), old.tip(),
                        old.ref(), old.actions(), List.copyOf(combined), old.associated()));
            }
            return;
        }
        if (items.size() >= MAX_ISSUES) {
            partial = true;
            Object remove = null;
            for (var e : items.entrySet()) if (e.getValue().severity() < severity) { remove = e.getKey(); break; }
            if (remove == null) return;
            items.remove(remove);
        }
        if (lines.size() > MAX_LINES) { partial = true; lines = lines.subList(0, MAX_LINES); }
        int actions = detail && target != null ? target.actions(player) : 0;
        // A job keeps its visual identity as its state changes (e.g. stopped -> replaced).
        // This opaque id is never accepted as a capability or used to look up a target.
        var dispatch = target != null && target.job() != null && target.job().trace != null
                ? target.job().trace.dispatch : identity instanceof UUID id ? id : null;
        long display = !detail ? 0 : dispatch == null ? session.id(identity)
                : dispatch.getLeastSignificantBits() | Long.MIN_VALUE;
        items.put(identity, new Issue(display, severity, item, reason, tip,
                actions == 0 ? 0 : session.bind(target), actions, List.copyOf(lines), List.of()));
    }

    void preview(PlanTrace trace) {
        plan = trace;
        product = trace.target.what();
        partial |= trace.partial;
        // The first actionable shortage is already shown in each loop. A second missing
        // input in the same component is still an independent shortage.
        var covered = new HashSet<AEKey>();
        for (var ring : trace.rings) covered.add(cycle(ring, null));
        for (var e : trace.gaps.entrySet()) {
            var key = e.getKey();
            var gap = e.getValue();
            if (covered.contains(key)) continue;
            var lines = new ArrayList<Line>();
            gap(lines, key, gap);
            path(lines, key);
            var recipe = Optional.ofNullable(trace.firstUse.get(key));
            TraceTarget target = recipe.map(s -> planned(s.pattern(), lines)).orElse(null);
            var title = gap.seed() ? "seed" : recipe.isPresent() && recipe.get().tools().containsKey(key) ? "tool"
                    : grid.getCraftingService().getCraftingFor(key).isEmpty() ? "missing_source" : "missing";
            if (target != null) lines.add(new Line(text("consumer", location(target))));
            add(new Entry(key, title), BLOCKED, key, text(title), text(target != null ? "consumer_hint" : "supply"), target, lines);
        }
        if (!trace.feasible && items.isEmpty()) {
            String key = trace.result == null ? "" : "gtlcore.ae.graph.failure." + trace.result.name().toLowerCase(Locale.ROOT);
            add("failure", CHECK, product, key.isEmpty() ? text("unknown") : Component.translatable(key),
                    text("retry"), null, List.of());
        }
        if (items.isEmpty()) add("ready", NORMAL, product,
                text(plan.result == GraphPlan.Result.FEASIBLE_NOT_PROVEN_OPTIMAL ? "not_optimal" : "ready"), text("original"),
                null, List.of(new Line(product, text("goal", product.getDisplayName(), amount(product, trace.target.amount())))));
    }

    private void gap(List<Line> lines, AEKey key, PlanTrace.Gap gap) {
        lines.add(new Line(key, text("short", key.getDisplayName(), amount(key, gap.missing()))));
        lines.add(new Line(text("need", amount(key, gap.need()), amount(key, gap.available()))));
    }

    private boolean closed(PlanTrace.Ring ring) {
        if (!ring.attempted() || plan.partial || plan.result != GraphPlan.Result.MISSING_SEED) return false;
        // A cut in patternTimes by itself doesn't exclude alternative recipes or stocked intermediates.
        for (var edge : ring.path()) {
            if (edge.step().pattern() == null && !plan.attempted.containsKey(edge.step())) return false;
            var choices = grid.getCraftingService().getCraftingFor(edge.product());
            if (choices.size() != 1 || !choices.iterator().next().equals(resolve(edge))
                    || grid.getStorageService().getCachedInventory().get(edge.product()) != 0
                    || grid.getCraftingService().canEmitFor(edge.product())) return false;
        }
        return true;
    }

    private IPatternDetails resolve(PlanTrace.Edge edge) {
        if (edge.step().pattern() != null) return edge.step().pattern();
        var key = plan.attempted.get(edge.step());
        if (key == null) return null;
        var possible = grid.getCraftingService().getCraftingFor(edge.product());
        if (possible.size() > 64) { partial = true; return null; }
        for (var entry : possible) if (key.equals(entry.getDefinition())) return entry;
        return null;
    }

    private AEKey cycle(PlanTrace.Ring ring, TraceCpu cpu) {
        var steps = ring.path();
        var first = steps.getFirst();
        AEKey start = first.product();
        AEKey key = steps.stream().map(PlanTrace.Edge::input).filter(plan.gaps::containsKey).findFirst().orElse(start);
        var deficit = plan.gaps.get(key);
        boolean waiting = cpu != null && steps.stream().allMatch(e -> cpu.waiting(e.input()) == 0
                && cpu.stored(e.input()) < e.step().inputs().get(e.input())
                && cpu.pending(e.product()) > 0
                && DispatchBook.order(cpu.link()).clocks.getOrDefault(e.product(), new DispatchBook.Stall()).elapsed >= 1200
                && (cpu.reason(e.product()) & WAITING_FOR_INPUTS.mask()) != 0);
        if (cpu != null && (!plan.feasible || ring.attempted())) return key;
        boolean running = plan.feasible && plan.result != null;
        boolean closed = deficit != null && deficit.boundary() && deficit.available().signum() == 0 && closed(ring);
        int severity = deficit != null ? BLOCKED : running && !waiting ? RING : CHECK;
        var entry = steps.stream().filter(e -> e.input().equals(key)).findFirst().orElseThrow();
        var unit = BigInteger.valueOf(entry.step().inputs().get(key));
        boolean later = deficit != null && deficit.available().compareTo(unit) >= 0;
        var reason = text(closed ? "closed" : ring.attempted() && plan.result == null ? "legacy_loop"
                : later ? "repeat_supply"
                : deficit != null ? "seed" : waiting ? "maybe_wait"
                : running ? "runnable" : "ring_check");
        var tip = text(closed ? "external" : deficit != null ? "supply" : waiting ? "check_supply" : "preserve");
        var lines = new ArrayList<Line>();
        TraceTarget target = null;
        if (detail) {
            var path = start.getDisplayName().copy();
            for (var step : steps.subList(0, Math.min(6, steps.size())))
                path.append(" > ").append(step.input().getDisplayName());
            if (steps.size() > 6) path.append(" > ... > ").append(start.getDisplayName());
            if (steps.size() == 1 && first.step().pattern() != null) {
                var label = first.step().pattern().getPrimaryOutput().what().getDisplayName();
                lines.add(new Line(null, text("self", label, amount(key, first.step().outputs().get(key))), path, 0, 0));
            } else lines.add(new Line(null, path, text("direction"), 0, 0));
            if (deficit != null) {
                var have = deficit.available().min(unit);
                lines.add(new Line(key, text("first", amount(key, unit), amount(key, have), amount(key, unit.subtract(have))),
                        text("edge", entry.product().getDisplayName(), key.getDisplayName()), 0, 0));
                lines.add(new Line(text("total", amount(key, deficit.need()), amount(key, deficit.missing()))));
            }
            else if (plan.seeds.containsKey(key)) lines.add(new Line(key, text("reserve", key.getDisplayName(), amount(key, plan.seeds.get(key)))));
            if (ring.attempted()) lines.add(new Line(text("attempt")));
            for (var edge : steps) {
                if (lines.size() >= MAX_LINES) { partial = true; break; }
                var step = edge.step();
                var facts = new ArrayList<Line>();
                var source = planned(resolve(edge), facts);
                if (deficit != null ? edge == entry : edge == first) target = source;
                var line = text("edge", edge.product().getDisplayName(), edge.input().getDisplayName());
                var evidence = text("ratio", amount(edge.product(), edge.step().outputs().get(edge.product())),
                        edge.product().getDisplayName(), amount(edge.input(), edge.step().inputs().get(edge.input())),
                        edge.input().getDisplayName());
                if (source != null) {
                    evidence.append("  ").append(location(source));
                    facts.add(new Line(null, text(ring.attempted() ? "attempt_source" : "planned", location(source)),
                            text("position", source.entity().getBlockPos().toShortString()), 0, 0));
                } else if (facts.isEmpty()) facts.add(new Line(text("unavailable")));
                appendMaterials(facts, step.inputs(), "consumed");
                appendMaterials(facts, step.outputs(), "declared");
                appendMaterials(facts, step.tools(), "reused");
                if (ring.attempted() && facts.size() < MAX_LINES) facts.add(new Line(text("attempt")));
                if (step.runs().signum() > 0 && !ring.attempted() && facts.size() < MAX_LINES)
                    facts.add(new Line(text("runs", step.runs().toString())));
                lines.add(new Line(edge.product(), line, evidence,
                        source == null ? 0 : session.bind(source), source == null ? 0 : source.actions(player), List.copyOf(facts)));
            }
        }
        var id = new Entry(start, "ring");
        if (detail) for (var edge : steps) if (!edge.product().equals(key))
            affected.computeIfAbsent(id, k -> new LinkedHashSet<>()).add(edge.product());
        add(id, severity, key, reason, tip, target, lines);
        return key;
    }
    private void appendMaterials(List<Line> lines, Map<AEKey, Long> stacks, String key) {
        for (var entry : stacks.entrySet()) {
            if (lines.size() >= MAX_LINES) { partial = true; return; }
            var item = entry.getKey();
            lines.add(new Line(item, text(key, amount(item, entry.getValue()), TraceEvidence.name(item))));
        }
    }

    private TraceTarget planned(IPatternDetails pattern, List<Line> lines) {
        if (!detail || pattern == null || !(grid.getCraftingService() instanceof CraftingService service)) return null;
        var possible = new ArrayList<TraceTarget>();
        int checked = 0;
        for (var provider : service.getProviders(pattern)) {
            if (++checked > 16) { partial = true; break; }
            var target = TraceTarget.resolve(player, grid, provider, pattern, null, true);
            if (target != null && target.slot() >= 0) possible.add(target);
        }
        if (possible.size() == 1 && checked == 1) return possible.getFirst();
        for (var target : possible) if (lines.size() < MAX_LINES)
            lines.add(new Line(null, text("candidate", location(target)), null, session.bind(target), target.actions(player)));
        return null;
    }

    private void path(List<Line> lines, AEKey key) {
        if (plan == null || product.equals(key) || !detail) return;
        var path = plan.route(key);
        if (path.isEmpty()) return;
        int begin = Math.max(0, path.size() - Math.max(0, MAX_LINES - lines.size()));
        if (begin > 0 || !path.getFirst().product().equals(product)) partial = true;
        for (var edge : path.subList(begin, path.size())) {
            lines.add(new Line(edge.product(), text("edge", edge.product().getDisplayName(), edge.input().getDisplayName())));
        }
    }
    private static Component location(TraceTarget t) {
        return t.slot() < 0 ? t.sourceName() : text("location", t.sourceName(), t.slot() + 1);
    }
    private Line source(TraceTarget t) {
        return new Line(null, location(t), text("position", t.entity().getBlockPos().toShortString()),
                session.bind(t), t.actions(player));
    }

    void active(TraceCpu cpu) {
        product = cpu.output().what();
        var order = DispatchBook.order(cpu.link());
        plan = order.plan;
        partial = order.partial || plan != null && plan.partial;
        if (cpu.suspended()) {
            add("pause", NORMAL, product, text("paused"), text("resume"), null, List.of());
            return;
        }
        if (!cpu.active()) add("offline", BLOCKED, product, text("cpu_off"), text("power"), null, List.of());
        var keys = new LinkedHashSet<AEKey>();
        keys.add(product);
        var visible = new HashSet<AEKey>();
        var successful = new HashSet<AEKey>();
        var probes = new HashMap<AEKey, DispatchBook.Preflight>();
        for (var p : order.probes.values()) if (now - p.at() <= 60) {
            var key = p.key() == null ? product : p.key();
            keys.add(key);
            probes.put(key, p);
        }
        for (var b : order.branches.values()) {
            if (!b.accepted) continue;
            if (b.receipt == null && !b.plan.equals(order.planId)) continue;
            keys.add(b.output);
            if (now - b.lastAttempt < 40) successful.add(b.output);
            if (b.receipt != null && b.receipt.retired) {
                if (b.receipt.cancelled && cpu.waiting(b.output) > 0)
                    add(new Entry(b.output, "cancelled"), CHECK, b.output, text("cancelled"), text("check_supply"), null,
                            List.of(new Line(text("sent_back", amount(b.output, b.receipt.returned)))));
                continue;
            }
            var job = b.job.get();
            if (job != null && job.done() && !job.cancelled) continue;
            if (job == null && b.receipt == null && cpu.waiting(b.output) == 0) continue;
            visible.add(b.output);
            branch(b, job, cpu);
            if (now - b.lastProgress < 40) successful.add(b.output);
        }
        for (var b : order.branches.values()) {
            if (b.accepted || !b.plan.equals(order.planId) || now - b.lastAttempt > 60) continue;
            boolean progressing = successful.contains(b.output);
            if (cpu.pending(b.output) <= 0 && !b.uncertain) continue;
            var t = TraceTarget.resolve(player, grid, b.provider.get(), b.pattern, null, false);
            var lines = new ArrayList<Line>();
            Component reason = b.uncertain ? text("uncertain") : text("refused");
            if (!b.uncertain && plan != null && plan.result != null) graphRejection = true;
            if (detail && !b.output.equals(product))
                lines.add(new Line(product, text("affected_order", product.getDisplayName(), amount(product, cpu.remaining()))));
            if (detail && t != null) {
                lines.add(new Line(text("last_reject", location(t))));
                if (b.attempts > 1) lines.add(new Line(text("retries", b.attempts)));
                for (var e : b.inputs.entrySet()) lines.add(new Line(e.getKey(),
                        text("tried", TraceEvidence.name(e.getKey()), amount(e.getKey(), e.getValue()))));
                lines.add(new Line(text("retry_at", (now - b.first) / 20)));
                path(lines, b.output);
            }
            int mask = cpu.reason(b.output);
            boolean refused = (mask & PROVIDER_REJECTED.mask()) != 0;
            if (t != null && !b.rejection.isBlank()) reason = Component.translatable(b.rejection);
            boolean full = b.rejection.equals("gtl_enhancedcore.diagnostic.iv_queue");
            if (full && t != null && t.online()) b.sample(null, now, cpu.waiting(b.output));
            boolean repeated = b.attempts > 1 && now - b.lastAttempt < 40 && t != null && t.online();
            int severity = progressing ? NORMAL : full ? b.stalled >= 1200 ? CHECK : NORMAL
                    : (refused || repeated) && !b.uncertain && !visible.contains(b.output) ? BLOCKED : CHECK;
            String advice = full ? "observe" : t != null && t.source() instanceof MEPatternBufferPartMachine
                    ? "check_pattern" : "provider_hint";
            if (t != null) {
                String observed = switch (b.rejection) {
                    case "gtl_enhancedcore.diagnostic.iv_off" -> "orders_off";
                    case "gtl_enhancedcore.diagnostic.iv_match" -> "no_match";
                    case "gtl_enhancedcore.diagnostic.iv_ambiguous" -> "ambiguous";
                    case "gtl_enhancedcore.diagnostic.iv_changed", "gtl_enhancedcore.diagnostic.iv_route" -> "obsolete";
                    case "gtl_enhancedcore.diagnostic.iv_queue" -> "full";
                    default -> null;
                };
                if (observed != null) {
                    if (detail) lines.add(new Line(reason));
                    reason = text(observed);
                    if (observed.equals("orders_off")) advice = "orders_hint";
                    if (observed.equals("obsolete")) advice = "check_supply";
                }
            }
            add(new Cause(b.output, b.rejection), severity, b.output, reason, text(advice), t, lines);
            visible.add(b.output);
        }
        if (plan != null) {
            if (plan.steps.size() <= 256) {
                for (var step : plan.steps) keys.addAll(step.outputs().keySet());
            } else partial = true;
            for (var key : plan.gaps.keySet()) {
                if ((cpu.reason(key) & WAITING_FOR_EXTERNAL.mask()) != 0) keys.add(key);
            }
        }
        int checks = 0;
        for (var key : keys) {
            if (visible.contains(key)) continue;
            if (++checks > 128) { partial = true; break; }
            query(cpu, order, key, probes.get(key), !probes.isEmpty());
        }
        if (plan != null) for (var ring : plan.rings) cycle(ring, cpu);
        partial |= cpu.figures().partial;
        if (items.isEmpty() && detail) {
            var lines = List.of(new Line(product, text("left", product.getDisplayName(), amount(product, cpu.remaining()))));
            add("active", NORMAL, product, text(order.plan == null && order.branches.isEmpty() ? "relink" : "processing"),
                    text("observe"), null, lines);
        }
    }

    private void query(TraceCpu cpu, DispatchBook.Order order, AEKey key, DispatchBook.Preflight probe, boolean hasProbe) {
        int mask = cpu.reason(key);
        // GRAPH exposes the last provider failure as a fallback for *every*
        // pending key. A real push identifies the affected step more precisely.
        if (graphRejection) mask &= ~PROVIDER_REJECTED.mask();
        if (plan != null && plan.result != null || hasProbe) {
            if (!key.equals(product))
                mask &= WAITING_FOR_EXTERNAL.mask() | WAITING_FOR_OUTPUTS.mask() | RECOVERY_PENDING.mask()
                        | WAITING_FOR_INPUTS.mask() | WAITING_FOR_CAPACITY.mask();
            if (hasProbe) mask &= ~(MISSING_TOOL.mask() | NO_PROVIDER.mask() | PROVIDERS_BUSY.mask()
                    | PROVIDER_REJECTED.mask() | INSUFFICIENT_POWER.mask());
            if (probe != null) mask |= switch (probe.reason()) {
                case "MISSING_TOOL" -> MISSING_TOOL.mask();
                case "PROVIDER_OFFLINE" -> NO_PROVIDER.mask();
                case "PROVIDERS_BUSY" -> PROVIDERS_BUSY.mask();
                case "PROVIDER_REJECTED" -> PROVIDER_REJECTED.mask();
                case "WAIT_ENERGY" -> INSUFFICIENT_POWER.mask();
                case "PLAN_STALE_OR_PROVIDER_OFFLINE" -> PLAN_STALE.mask();
                default -> 0;
            };
        }
        if (mask == 0 && !product.equals(key)) return;
        var clock = order.clocks.computeIfAbsent(key, ignored -> new DispatchBook.Stall());
        long waiting = cpu.waiting(key);
        boolean slow = clock.observe(now, cpu.stored(key), waiting, cpu.pending(key), false);
        if (mask == 0 && (!slow || waiting == 0)) return;
        var causes = new ArrayList<>(CraftingDispatchReason.decode(mask));
        int hard = NO_PROVIDER.mask() | CPU_INACTIVE.mask() | MISSING_TOOL.mask() | INSUFFICIENT_POWER.mask();
        int caution = DISPATCH_IN_DOUBT.mask() | PLAN_STALE.mask() | PROVIDER_REJECTED.mask();
        causes.sort(Comparator.comparingInt(c -> (c.mask() & hard) != 0 ? 0 : (c.mask() & caution) != 0 ? 1 : 2));
        int severity = (mask & hard) != 0 ? BLOCKED : (mask & caution) != 0 || slow ? CHECK : NORMAL;
        if (severity == NORMAL && (!detail || !items.isEmpty())) return;
        if (slow && (mask & WAITING_FOR_INPUTS.mask()) != 0 && items.values().stream().anyMatch(i -> i.severity() == BLOCKED)) return;
        Component title = causes.isEmpty() ? text("stalled") : Component.translatable(causes.getFirst().translationKey());
        var lines = new ArrayList<Line>();
        TraceTarget t = null;
        if (detail) {
            lines.add(new Line(key, clock.pending < 0 ? text("cpu_wait", amount(key, waiting), amount(key, clock.stored))
                    : text("held", amount(key, clock.stored), amount(key, waiting), amount(key, clock.pending))));
            for (int i = 1; i < causes.size(); i++) lines.add(new Line(Component.translatable(causes.get(i).translationKey())));
            if (order.replans > 1 && slow) lines.add(new Line(text("replans", order.replans)));
            if (plan != null && severity > NORMAL) {
                var producing = plan.steps.stream().filter(s -> s.outputs().containsKey(key)).limit(2).toList();
                if (producing.size() == 1) {
                    var step = producing.getFirst();
                    t = planned(step.pattern(), lines);
                    if (t != null) lines.add(new Line(text("planned", location(t))));
                    if ((mask & WAITING_FOR_INPUTS.mask()) != 0) step.inputs().forEach((input, quantity) -> {
                        long have = cpu.stored(input);
                        if (have >= quantity || lines.size() >= MAX_LINES) return;
                        lines.add(new Line(input, text("input", input.getDisplayName(),
                                amount(input, quantity), amount(input, have), amount(input, quantity - have))));
                        if (lines.size() < MAX_LINES)
                            lines.add(new Line(text("me_stock", amount(input, grid.getStorageService().getCachedInventory().get(input)),
                                    amount(input, have))));
                        if (cpu.waiting(input) > 0 && lines.size() < MAX_LINES && cpu.pending(input) >= 0)
                            lines.add(new Line(text("transit", amount(input, cpu.waiting(input)), amount(input, cpu.pending(input)))));
                    });
                }
            }
            path(lines, key);
        }
        add(new Cause("cpu", mask == 0 ? key : mask), severity, key, title,
                text((mask & INSUFFICIENT_POWER.mask()) != 0 ? "power" : severity == NORMAL ? "observe" : "check_supply"), t, lines);
    }

    private void branch(DispatchBook.Branch b, IvJob job, TraceCpu cpu) {
        var t = TraceTarget.resolve(player, grid, b.provider.get(), b.pattern, job, false);
        AEKey key = b.output;
        var lines = new ArrayList<Line>();
        int severity = NORMAL;
        Component reason = text("accepted"), tip = text("observe");
        String code = "accepted";
        if (t == null || b.receipt != null && (job == null || t.control() == null)) {
            code = TraceTarget.missing(player, grid, b.provider.get(), job);
            if (job == null && b.receipt == null && code.equals("relink")) code = "opaque";
            severity = switch (code) {
                case "removed", "replaced", "binding", "network" -> BLOCKED;
                case "opaque" -> b.stalled >= 1200 ? CHECK : NORMAL;
                default -> CHECK;
            };
            reason = text(code);
            if (code.equals("denied") || code.equals("dimension")) t = null;
            tip = text(t != null && t.source() instanceof MEPatternBufferPartMachine ? "no_control" : "unavailable");
            if (detail && t != null) lines.add(source(t));
            add(b.id, severity, key, reason, tip, t, lines);
            return;
        }
        if (t.online()) b.sample(job, now, job == null ? cpu.waiting(key) : -1);
        if (job == null) {
            if (b.stalled >= 1200) severity = CHECK;
            reason = text("opaque");
            tip = text("provider_hint");
        } else {
            var m = t.control();
            var logic = m.getRecipeLogic();
            List<Line> missing = List.of();
            if (job.cancelled) code = "cancelled";
            else if (!m.isFormed()) code = "structure";
            else if (!t.online()) code = "network";
            else if (!job.pending.isEmpty()) {
                code = "delivery";
                if (job.waitingDetail != null && job.waitingDetail.getContents() instanceof TranslatableContents c
                        && c.getKey().contains("iv_output_")) {
                    code = c.getKey().substring(c.getKey().lastIndexOf("iv_output_"));
                    if (code.equals("iv_output_progress")) code = "delivery";
                }
            } else if (!logic.isWorkingEnabled()) code = "off";
            else if (!m.isRecipeLogicAvailable() || m.getMultiblockState().hasError()) code = "parts";
            else if (job.halted) code = "halt";
            else if (!job.error.isEmpty()) {
                code = switch (job.error) {
                    case "gtl_enhancedcore.diagnostic.power" -> GridInsights.reserveBlocked(m) ? "reserve_power" : "low_power";
                    case "gtl_enhancedcore.diagnostic.iv_catalyst" -> "ingredient";
                    case "gtl_enhancedcore.diagnostic.iv_parallel", "gtl_enhancedcore.diagnostic.iv_threads" -> "queue";
                    case "gtl_enhancedcore.diagnostic.iv_ae" -> "network";
                    case "gtl_enhancedcore.diagnostic.iv_lock" -> "lock";
                    case "gtl_enhancedcore.diagnostic.voltage" -> "voltage";
                    default -> "condition";
                };
                code = TraceEvidence.condition(job, code);
                if (code.equals("ingredient") && t.source() instanceof MEPatternBufferPartMachine buffer) {
                    missing = TraceEvidence.fixed(buffer, job);
                    if (!missing.isEmpty()) code = "fixed";
                }
            } else code = job.active() ? "working" : "queue";
            severity = switch (code) {
                case "queue", "working", "delivery" -> b.stalled >= 1200 ? CHECK : NORMAL;
                default -> BLOCKED;
            };
            reason = text(code);
            tip = text(switch (code) {
                case "off" -> "switch";
                case "heat" -> "heat_hint";
                case "fixed" -> "tool_hint";
                case "structure", "parts" -> "build";
                case "low_power", "voltage", "reserve_power", "iv_output_power", "power_offline" -> "power";
                case "research" -> "research_hint";
                case "ingredient", "lock" -> "check_pattern";
                case "iv_output_storage", "iv_output_request_limit", "iv_output_rejected" -> "storage";
                default -> severity == NORMAL ? "observe" : "inspect";
            });
            if (detail) {
                lines.add(new Line(null, text("machine", t.name()), text("position", m.getPos().toShortString()), 0, 0));
                if (t.slot() < 0) {
                    var inventory = t.source().getTerminalPatternInventory();
                    boolean empty = job.slot >= 0 && job.slot < inventory.size() && inventory.getStackInSlot(job.slot).isEmpty();
                    lines.add(new Line(text(empty ? "slot_empty" : "moved", job.slot + 1)));
                }
                else lines.add(source(t));
                lines.addAll(missing);
                if (!job.pending.isEmpty()) {
                    for (var e : job.pending.entrySet()) if (lines.size() < MAX_LINES)
                        lines.add(new Line(e.getKey(), text("delivery_count", e.getKey().getDisplayName(),
                                amount(e.getKey(), e.getValue())), job.waitingDetail, 0, 0));
                }
                if (job.pending.isEmpty() && !job.error.isEmpty() && missing.isEmpty() && !code.equals("off"))
                    lines.add(TraceEvidence.conditionLine(job));
                lines.add(new Line(text("batch", job.totalOperations, job.completedOperations, job.pendingOperations)));
                long outstanding = cpu.waiting(key);
                if (outstanding > 0) lines.add(new Line(text("cpu_wait", amount(key, outstanding), amount(key, cpu.stored(key)))));
                lines.add(new Line(product, text("left", product.getDisplayName(), amount(product, cpu.remaining()))));
                if (job.active()) lines.add(new Line(text("progress", job.elapsed, job.duration, job.energyLeft.toString())));
                if (job.trace.returned.signum() > 0 || !job.pending.isEmpty())
                    lines.add(new Line(key, text("returned", amount(key, job.trace.returned), amount(key, job.pendingProduct(key)))));
                lines.add(new Line(text("recipe", job.recipe.id.toString())));
                var related = allocations.computeIfAbsent(key, unused -> new ArrayList<>());
                if (related.size() < MAX_LINES) {
                    var label = text("other_batch", t.name(), reason);
                    var count = text("batch", job.totalOperations, job.completedOperations, job.pendingOperations);
                    int index = severity == BLOCKED ? 0 : related.size();
                    related.add(index, new Line(key, label, count, session.bind(t), t.actions(player),
                            List.copyOf(lines.subList(0, Math.min(MAX_LINES, lines.size())))));
                } else partial = true;
            }
        }
        if (detail) {
            if (job == null && t != null) lines.add(source(t));
            if (!product.equals(key)) lines.add(Math.min(1, lines.size()),
                    new Line(product, text("affected_order", product.getDisplayName(), amount(product, cpu.remaining()))));
            if (b.stalled >= 20 && severity >= CHECK) lines.add(new Line(text("elapsed", b.stalled / 20)));
            path(lines, key);
            lines.add(new Line(text("dispatch", b.operations, b.attempts)));
            if (b.pattern != null) lines.add(new Line(text("accepted_at", (now - b.first) / 20)));
            if (job != null) {
                if (job.trace.started > 0) lines.add(new Line(text("start_at", (now - job.trace.started) / 20)));
                if (job.trace.completed > 0) lines.add(new Line(text("finish_at", (now - job.trace.completed) / 20)));
                if (job.trace.delivery > 0) lines.add(new Line(text("delivery_ago", (now - job.trace.delivery) / 20)));
            }
            for (var e : b.inputs.entrySet()) lines.add(new Line(e.getKey(),
                    text("sent", e.getKey().getDisplayName(), amount(e.getKey(), e.getValue()))));
            if (!b.selected.equals(b.inputs)) for (var e : b.selected.entrySet()) lines.add(new Line(e.getKey(),
                    text("cap_input", e.getKey().getDisplayName(), amount(e.getKey(), e.getValue()))));
            if (job != null) for (var e : job.virtual.entrySet()) lines.add(new Line(e.getKey(),
                    text("virtual", TraceEvidence.name(e.getKey()), amount(e.getKey(), e.getValue()))));
        }
        Object identity = t != null && t.control() != null && Set.of("off","structure","parts").contains(code)
                ? new Cause(t.control(), code) : b.id;
        add(identity, severity, key, reason, tip, t, lines);
    }
}

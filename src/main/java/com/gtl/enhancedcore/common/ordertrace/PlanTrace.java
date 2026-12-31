package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.*;
import java.math.BigInteger;
import java.util.*;
import org.cgse.core.GraphPlan;
import org.gtlcore.gtlcore.integration.ae2.graph.AeGraphPlan;

/** A bounded projection of the chosen recipe variants. Edges point from a product to its inputs. */
final class PlanTrace {
    static final int MAX_RECIPES = 2048, MAX_EDGES = 8192;
    private static final Map<ICraftingPlan, PlanTrace> CACHE = new com.google.common.collect.MapMaker().weakKeys().makeMap();
    record Step(IPatternDetails pattern, Map<AEKey, Long> inputs, Map<AEKey, Long> outputs,
                Map<AEKey, Long> tools, BigInteger runs) {}
    record Edge(AEKey product, AEKey input, Step step) {}
    record Ring(List<Edge> path, boolean attempted) {
        boolean includes(AEKey key) { return path.stream().anyMatch(e -> e.input.equals(key)); }
    }
    record Gap(BigInteger need, BigInteger available, BigInteger missing, boolean seed, boolean boundary) {}
    final Map<AEKey, Gap> gaps = new LinkedHashMap<>();
    final Map<AEKey, Long> seeds = new LinkedHashMap<>();
    final Map<AEKey, List<Edge>> dependencies = new LinkedHashMap<>();
    private final Map<AEKey, Edge> parents = new HashMap<>();
    final Map<AEKey, Step> firstUse = new HashMap<>();
    final List<Step> steps = new ArrayList<>();
    final Map<Step, AEItemKey> attempted = new IdentityHashMap<>();
    final List<Ring> rings = new ArrayList<>();
    final GenericStack target;
    final boolean feasible;
    GraphPlan.Result result;
    boolean partial;
    int edges;

    private PlanTrace(GenericStack target, boolean feasible) { this.target = target; this.feasible = feasible; }

    static PlanTrace capture(ICraftingPlan plan) {
        var found = CACHE.get(plan);
        if (found != null) return found;
        var trace = new PlanTrace(plan.finalOutput(), !plan.simulation());
        if (plan instanceof AeGraphPlan graph) trace.graph(graph);
        else trace.legacy(plan);
        trace.findRings(false);
        trace.indexRoutes();
        if (!trace.feasible && plan instanceof AeGraphPlan graph) trace.boundaries(graph);
        else if (!trace.feasible) trace.recursion(LegacyTrace.failed(plan));
        if (CACHE.size() >= 64) CACHE.clear();
        CACHE.put(plan, trace);
        return trace;
    }
    static void clear() { CACHE.clear(); LegacyTrace.clear(); }

    private void recursion(LegacyTrace.Failed failed) {
        if (failed == null) return;
        partial |= failed.partial();
        var paths = new PlanTrace(target, false);
        paths.gaps.putAll(gaps);
        for (var step : steps) paths.add(step);
        for (var candidate : failed.candidates()) {
            if (!gaps.containsKey(candidate.requested())) continue;
            var edge = new Step(null, candidate.inputs(), candidate.outputs(), Map.of(), BigInteger.ZERO);
            attempted.put(edge, candidate.definition());
            paths.add(edge);
        }
        paths.findRings(true);
        for (var ring : paths.rings) {
            if (ring.path().stream().anyMatch(e -> attempted.containsKey(e.step()))
                    && ring.path().stream().anyMatch(e -> gaps.containsKey(e.input()))) rings.add(ring);
        }
        partial |= paths.partial;
    }

    // A shortage can cut the back edge out of patternTimes. Use only the catalog captured by this
    // particular solver invocation and only at an explicit cycle boundary. Never add it to the order.
    private void boundaries(AeGraphPlan graph) {
        if (gaps.values().stream().noneMatch(Gap::boundary)) return;
        if (graph.bindings().size() > MAX_RECIPES) { partial = true; return; }
        var candidates = new PlanTrace(target, false);
        candidates.gaps.putAll(gaps);
        for (var pattern : graph.bindings().values()) {
            if (candidates.edges >= MAX_EDGES) { partial = true; break; }
            if (!pattern.supportsPushInputsToExternalInventory()) continue;
            var inputs = new LinkedHashMap<AEKey, Long>();
            var outputs = new LinkedHashMap<AEKey, Long>();
            boolean definite = true;
            for (var input : pattern.getInputs()) {
                var possible = input.getPossibleInputs();
                if (possible.length != 1) { definite = false; break; }
                inputs.merge(possible[0].what(), Math.multiplyExact(input.getMultiplier(), possible[0].amount()), Math::addExact);
            }
            if (!definite) continue;
            for (var out : pattern.getOutputs()) outputs.merge(out.what(), out.amount(), Math::addExact);
            candidates.add(new Step(pattern, inputs, outputs, Map.of(), BigInteger.ZERO));
        }
        candidates.findRings(true);
        for (var ring : candidates.rings) {
            if (gaps.entrySet().stream().anyMatch(e -> e.getValue().boundary && ring.includes(e.getKey())
                    && rings.stream().noneMatch(r -> r.includes(e.getKey())))) rings.add(ring);
        }
        partial |= candidates.partial;
    }

    private void graph(AeGraphPlan view) {
        var graph = view.graph();
        result = graph.result();
        for (var entry : graph.seeds().entrySet()) {
            if (seeds.size() >= 256) { partial = true; break; }
            seeds.put(entry.getKey(), entry.getValue());
        }
        for (var entry : graph.missingExact().entrySet()) {
            if (gaps.size() >= 256) { partial = true; break; }
            AEKey key = entry.getKey();
            var missing = entry.getValue();
            var need = graph.initialExact().getOrDefault(key, missing).max(missing);
            var boundary = graph.missingBoundary(key);
            boolean cycle = boundary != null && boundary.source() == GraphPlan.MissingSource.CYCLE_BOUNDARY;
            gaps.put(key, new Gap(need, need.subtract(missing), missing,
                    seeds.containsKey(key) || cycle || boundary != null && boundary.explicitFinalSeed(), cycle));
        }
        if (graph.recipes().size() > MAX_RECIPES * 4) { partial = true; return; }
        for (var entry : graph.patternTimesExact().entrySet()) {
            if (steps.size() >= MAX_RECIPES || edges >= MAX_EDGES) { partial = true; break; }
            var recipe = graph.recipes().get(entry.getKey());
            if (recipe == null || entry.getValue().signum() <= 0) continue;
            var tools = new LinkedHashMap<>(recipe.configurationInputs());
            tools.putAll(recipe.reusableInputs());
            var inputs = new LinkedHashMap<AEKey,Long>();
            for (var slot : recipe.slots())
                if (!slot.configuration() && !slot.reusable()) inputs.merge(slot.key(), slot.amount(), Math::addExact);
            add(new Step(view.bindings().get(recipe.binding()), Map.copyOf(inputs), recipe.outputs(),
                    Map.copyOf(tools), entry.getValue()));
        }
    }

    private void legacy(ICraftingPlan plan) {
        var used = plan.usedItems();
        for (var e : plan.missingItems()) {
            if (gaps.size() >= 256) { partial = true; break; }
            var amount = BigInteger.valueOf(e.getLongValue());
            var have = BigInteger.valueOf(used.get(e.getKey()));
            gaps.put(e.getKey(), new Gap(amount.add(have), have, amount, false, false));
        }
        for (var entry : plan.patternTimes().entrySet()) {
            if (steps.size() >= MAX_RECIPES || edges >= MAX_EDGES) { partial = true; break; }
            var pattern = entry.getKey();
            var inputs = new LinkedHashMap<AEKey, Long>();
            var outputs = new LinkedHashMap<AEKey, Long>();
            for (var input : pattern.getInputs()) {
                var possible = input.getPossibleInputs();
                if (possible.length == 1)
                    inputs.merge(possible[0].what(), Math.multiplyExact(input.getMultiplier(), possible[0].amount()), Math::addExact);
            }
            for (var stack : pattern.getOutputs()) outputs.merge(stack.what(), stack.amount(), Math::addExact);
            add(new Step(pattern, inputs, outputs, Map.of(), BigInteger.valueOf(entry.getValue())));
        }
    }

    private void add(Step step) {
        steps.add(step);
        step.inputs.keySet().forEach(k -> firstUse.putIfAbsent(k, step));
        step.tools.keySet().forEach(k -> firstUse.putIfAbsent(k, step));
        for (var product : step.outputs.keySet()) {
            for (var input : step.inputs.keySet()) {
                // Do not claim an unchanged container, mould or catalyst is a productive feedback loop.
                if (step.outputs.containsKey(input) && step.outputs.get(input).equals(step.inputs.get(input))) continue;
                if (++edges > MAX_EDGES) { partial = true; return; }
                dependencies.computeIfAbsent(product, k -> new ArrayList<>()).add(new Edge(product, input, step));
            }
        }
    }

    // Compute a shortest product -> requirement tree once for this plan. Menu refreshes read
    // a bounded parent chain instead of searching the whole graph for every stalled branch.
    private void indexRoutes() {
        var queue = new ArrayDeque<AEKey>();
        var root = target.what();
        queue.add(root);
        while (!queue.isEmpty()) {
            var key = queue.remove();
            for (var edge : dependencies.getOrDefault(key, List.of()))
                if (!edge.input.equals(root) && parents.putIfAbsent(edge.input, edge) == null) queue.add(edge.input);
        }
    }

    List<Edge> route(AEKey input) {
        var result = new ArrayList<Edge>();
        Edge edge;
        while ((edge = parents.get(input)) != null && result.size() <= TraceView.MAX_LINES) {
            result.add(edge);
            input = edge.product;
        }
        Collections.reverse(result);
        return result;
    }

    /** Iterative Kosaraju pass followed by one shortest return path per component, never all simple cycles. */
    private void findRings(boolean attempted) {
        var reverse = new HashMap<AEKey, List<AEKey>>();
        dependencies.forEach((key, list) -> list.forEach(edge ->
                reverse.computeIfAbsent(edge.input, unused -> new ArrayList<>()).add(key)));
        var visited = new HashSet<AEKey>();
        var finish = new ArrayDeque<AEKey>();
        record Visit(AEKey key, boolean exiting) {}
        var stack = new ArrayDeque<Visit>();
        for (var root : dependencies.keySet()) {
            stack.push(new Visit(root, false));
            while (!stack.isEmpty()) {
                var node = stack.pop();
                if (node.exiting) { finish.push(node.key); continue; }
                if (!visited.add(node.key)) continue;
                stack.push(new Visit(node.key, true));
                for (var edge : dependencies.getOrDefault(node.key, List.of())) stack.push(new Visit(edge.input, false));
            }
        }
        visited.clear();
        while (!finish.isEmpty()) {
            var root = finish.pop();
            if (!visited.add(root)) continue;
            var group = new LinkedHashSet<AEKey>();
            var todo = new ArrayDeque<AEKey>();
            todo.push(root);
            while (!todo.isEmpty()) {
                var key = todo.pop();
                group.add(key);
                for (var parent : reverse.getOrDefault(key, List.of())) if (visited.add(parent)) todo.push(parent);
            }
            if (group.size() == 1 && !reverse.getOrDefault(root, List.of()).contains(root)) continue;
            if (rings.size() >= 32) { partial = true; break; }
            var start = group.stream().filter(gaps::containsKey).findFirst().orElseGet(() ->
                    group.stream().filter(seeds::containsKey).findFirst().orElse(root));
            var path = path(start, start, group);
            if (!path.isEmpty()) rings.add(new Ring(path, attempted));
        }
    }

    List<Edge> path(AEKey start, AEKey end, Set<AEKey> group) {
        var queue = new ArrayDeque<AEKey>();
        var from = new HashMap<AEKey, Edge>();
        queue.add(start);
        while (!queue.isEmpty()) {
            var current = queue.remove();
            for (var edge : dependencies.getOrDefault(current, List.of())) {
                if (group != null && !group.contains(edge.input)) continue;
                if (edge.input.equals(end)) {
                    var path = new ArrayList<Edge>();
                    path.add(edge);
                    while (!current.equals(start)) {
                        var prev = from.get(current);
                        path.add(prev);
                        current = prev.product;
                    }
                    Collections.reverse(path);
                    return List.copyOf(path);
                }
                if (!edge.input.equals(start) && from.putIfAbsent(edge.input, edge) == null) queue.add(edge.input);
            }
        }
        return List.of();
    }
}

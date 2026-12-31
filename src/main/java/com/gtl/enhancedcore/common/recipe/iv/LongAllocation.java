package com.gtl.enhancedcore.common.recipe.iv;

import java.util.*;
import java.util.function.Predicate;

/** Integral allocation against a snapshot. Overlapping ingredients cannot double-spend stock. */
public final class LongAllocation {
    private LongAllocation() {}
    public record Supply<K>(K key, long amount, boolean consumable) {}
    public record Need<K>(Predicate<K> matches, long amount, boolean consumed) {}

    public static <K> Map<K, Long> plan(List<Supply<K>> stock, List<Need<K>> needs) {
        return plan(stock, needs, null);
    }

    /** Bounded proof of the edges actually admitted by this matching pass. No predicate is called twice. */
    public static final class Proof<K> {
        public static final int ROWS = 16;
        private final long[] masks = new long[ROWS], unit = new long[ROWS], amounts = new long[32];
        private final Object[] keys = new Object[32];
        private int fixed, chance, shared, seen, count;
        private boolean complete, truncated;

        public void clear() {
            fixed = chance = shared = seen = count = 0;
            complete = truncated = false;
            Arrays.fill(keys, null);
            Arrays.fill(masks, 0);
        }
        public boolean captured() { return complete; }
        public boolean partial() { return truncated || !complete; }
        public boolean overlaps() { return shared != 0; }
        public int size() { return complete ? count : 0; }
        public boolean fixed(int row) { return (fixed & 1 << row) != 0; }
        public boolean chanced(int row) { return (chance & 1 << row) != 0; }
        public long per(int row) { return unit[row]; }
        public long mask(int row) { return masks[row]; }
        public long quantity(int supply) { return amounts[supply]; }
        @SuppressWarnings("unchecked")
        public K key(int supply) { return (K) keys[supply]; }
        public void need(int row, long amount, boolean consume, boolean probabilistic) {
            if (row >= ROWS) { truncated = true; return; }
            unit[row] = amount;
            if (!consume) fixed |= 1 << row;
            if (probabilistic) chance |= 1 << row;
        }
        private void edge(int supply, int row, Supply<K> s) {
            if (row >= ROWS || supply >= keys.length) { truncated = true; return; }
            if ((seen & 1 << supply) != 0) shared |= 1 << supply;
            seen |= 1 << supply;
            masks[row] |= 1L << supply;
            amounts[supply] = s.amount;
            keys[supply] = s.key;
        }
    }

    public static <K> Map<K, Long> plan(List<Supply<K>> stock, List<Need<K>> needs, Proof<K> proof) {
        int source = stock.size() + needs.size(), sink = source + 1;
        List<List<Edge>> graph = new ArrayList<>();
        for (int i = 0; i <= sink; i++) graph.add(new ArrayList<>());
        // Item counts, fluid volumes and virtual requirements can each fit in a long
        // while their sum does not. Count unsatisfied sink edges instead.
        int unsatisfied = 0;
        for (int j = 0; j < needs.size(); j++) {
            Need<K> need = needs.get(j);
            if (need.amount < 0) throw new IllegalArgumentException("negative demand");
            if (need.amount > 0) unsatisfied++;
            add(graph, stock.size() + j, sink, need.amount);
        }
        for (int i = 0; i < stock.size(); i++) {
            Supply<K> supply = stock.get(i);
            if (supply.amount < 0) throw new IllegalArgumentException("negative supply");
            add(graph, source, i, supply.amount);
            for (int j = 0; j < needs.size(); j++) {
                Need<K> need = needs.get(j);
                if ((!need.consumed || supply.consumable) && need.matches.test(supply.key)) {
                    if (proof != null) proof.edge(i, j, supply);
                    add(graph, i, stock.size() + j, Math.min(supply.amount, need.amount));
                }
            }
        }
        if (proof != null) {
            proof.count = Math.min(Proof.ROWS, needs.size());
            proof.complete = true;
        }
        Edge[] path = new Edge[graph.size()];
        int[] parent = new int[graph.size()];
        int[] queue = new int[graph.size()];
        while (unsatisfied > 0) {
            Arrays.fill(parent, -1);
            parent[source] = source;
            int head = 0, tail = 0;
            queue[tail++] = source;
            while (head < tail && parent[sink] < 0) {
                int node = queue[head++];
                for (Edge edge : graph.get(node)) if (edge.left > 0 && parent[edge.to] < 0) {
                    path[edge.to] = edge;
                    parent[edge.to] = node;
                    queue[tail++] = edge.to;
                }
            }
            if (parent[sink] < 0) return null;
            long amount = Long.MAX_VALUE;
            for (int node = sink; node != source; node = parent[node]) amount = Math.min(amount, path[node].left);
            for (int node = sink; node != source; node = parent[node]) {
                Edge edge = path[node];
                edge.left -= amount;
                edge.reverse.left += amount;
            }
            // The search ends at the sink, so a saturated sink edge is never reversed.
            if (path[sink].left == 0) unsatisfied--;
        }
        Map<K, Long> consumed = new LinkedHashMap<>();
        for (int i = 0; i < stock.size(); i++) for (Edge edge : graph.get(i)) {
            // The only non-demand neighbor of a supply is the source (reverse edge).
            if (edge.to != source && needs.get(edge.to - stock.size()).consumed && edge.reverse.left > 0)
                consumed.merge(stock.get(i).key, edge.reverse.left, Math::addExact);
        }
        return consumed;
    }

    private static void add(List<List<Edge>> graph, int from, int to, long capacity) {
        Edge forward = new Edge(to, capacity), reverse = new Edge(from, 0);
        forward.reverse = reverse;
        reverse.reverse = forward;
        graph.get(from).add(forward);
        graph.get(to).add(reverse);
    }
    private static final class Edge {
        final int to;
        long left;
        Edge reverse;
        Edge(int to, long left) { this.to = to; this.left = left; }
    }
}

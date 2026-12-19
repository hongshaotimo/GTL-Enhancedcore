package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/** Conservative census of every finite slot, including air. Server-thread confined.
 * A changed slot retires this census; no partial or unverified index owns a write. */
final class TerminalBuildLimits {
    private static final int MAX_SITES = 131_072, MAX_RULES_PER_SITE = Long.SIZE;
    private static final int PAGE_SHIFT = 12, PAGE_SIZE = 1 << PAGE_SHIFT, PAGE_MASK = PAGE_SIZE - 1;
    private static final long PAGE_BYTES = PAGE_SIZE * (2L * Integer.BYTES + Long.BYTES) + 96;
    private static final int INITIAL_INDEX_REQUEST = 16;
    private static final float INDEX_LOAD = 0.75f;
    // Eight fully grown indexes/pages cost about 40 MiB. Explicitly account for
    // old+new arrays during growth; other job/Forge objects are not credited here.
    private static final long MAX_INDEX_BYTES = 48L << 20;
    private static long usedIndexBytes, peakedIndexBytes;
    private static final RuleGroup EMPTY = new RuleGroup(-1, null, new Rule[0]);
    private static final RuleGroup TOO_MANY_RULES = new RuleGroup(-2, null, new Rule[0]);
    private final ServerLevel level;
    private final TerminalBuildPatternAccessor access;
    private final BlockPos origin;
    private MultiblockState probe;
    private final Page[] pages = new Page[MAX_SITES >>> PAGE_SHIFT];
    private final LongOpenHashSet inspectedChunks = new LongOpenHashSet();
    private final IdentityHashMap<TraceabilityPredicate, RuleGroup> compiled = new IdentityHashMap<>();
    private final ArrayList<RuleGroup> groups = new ArrayList<>();
    private final HashMap<SimplePredicate, Rule> rules = new HashMap<>();
    // Projected states are only retained while this one Forge transaction is open.
    private final Int2ObjectLinkedOpenHashMap<Pending> staged = new Int2ObjectLinkedOpenHashMap<>(2);
    private final IdentityHashMap<Rule, Delta> deltas = new IdentityHashMap<>();
    private PositionIndex positions;
    private int size;
    private long reserved;
    private boolean inTransaction, paying;
    private String invalidated;

    TerminalBuildLimits(ServerLevel level, BlockPos origin, TerminalBuildPatternAccessor access) {
        this.level = level;
        this.access = access;
        this.origin = origin;
    }

    private static boolean finite(SimplePredicate rule) {
        return rule.minCount > 0 || rule.minLayerCount > 0 || rule.maxCount >= 0 || rule.maxLayerCount >= 0;
    }

    static boolean unrestricted(TraceabilityPredicate trace) {
        if (trace.isAny()) return true;
        for (var rule : trace.limited) if (finite(rule)) return false;
        return true;
    }

    String invalidated() { return invalidated; }

    private RuleGroup compile(TraceabilityPredicate trace) {
        var found = new ArrayList<Rule>();
        for (var test : trace.limited) {
            if (!finite(test)) continue;
            var rule = rules.computeIfAbsent(test, Rule::new);
            if (found.contains(rule)) continue;
            if (found.size() == MAX_RULES_PER_SITE) return TOO_MANY_RULES;
            found.add(rule);
        }
        if (found.isEmpty()) return EMPTY;
        var group = new RuleGroup(groups.size(), trace, found.toArray(Rule[]::new));
        groups.add(group);
        return group;
    }

    boolean record(BlockPos pos, int layer, TraceabilityPredicate trace) {
        RuleGroup group = compiled.computeIfAbsent(trace, this::compile);
        if (group == EMPTY) return true;
        long key = pos.asLong();
        if (group == TOO_MANY_RULES || size >= MAX_SITES || index(key) >= 0 || !roomForSite()) {
            invalidated = "limits";
            return false;
        }
        int id = size++;
        Page page = page(id);
        int at = id & PAGE_MASK;
        page.group[at] = group.id;
        page.layer[at] = layer;
        positions.put(key, id);
        inspectedChunks.add(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        long present = observe(pos, group, level.getBlockState(pos));
        page.present[at] = present;
        adjust(group, layer, present, 1);
        return invalidated == null;
    }

    private int index(long key) { return positions == null ? -1 : positions.get(key); }

    private Page page(int id) { return pages[id >>> PAGE_SHIFT]; }

    private boolean roomForSite() {
        int pageIndex = size >>> PAGE_SHIFT;
        long pageCost = pages[pageIndex] == null ? PAGE_BYTES : 0;
        int next = positions == null ? HashCommon.arraySize(INITIAL_INDEX_REQUEST, INDEX_LOAD) : positions.capacityForInsert();
        long indexCost = next == 0 ? 0 : PositionIndex.bytes(next);
        long request = pageCost + indexCost;
        if (request == 0) return true;
        if (!reserve(request)) return false;
        boolean indexInstalled = indexCost == 0, pageInstalled = pageCost == 0;
        try {
            if (!indexInstalled) {
                long old = positions == null ? 0 : PositionIndex.bytes(positions.capacity());
                if (positions == null) positions = new PositionIndex();
                else positions.grow(next);
                indexInstalled = true;
                release(old);
            }
            if (!pageInstalled) {
                pages[pageIndex] = new Page();
                pageInstalled = true;
            }
            return true;
        } finally {
            // Neither a failed allocation nor a partially installed page leaks
            // reservations. This phase cannot have placed or charged any block.
            if (!indexInstalled) release(indexCost);
            if (!pageInstalled) release(pageCost);
        }
    }

    private boolean reserve(long bytes) {
        if (bytes > MAX_INDEX_BYTES - usedIndexBytes) return false;
        usedIndexBytes += bytes;
        reserved += bytes;
        peakedIndexBytes = Math.max(peakedIndexBytes, usedIndexBytes);
        return true;
    }

    private void release(long bytes) {
        reserved -= bytes;
        usedIndexBytes -= bytes;
    }

    static long indexBytesHeld() { return usedIndexBytes; }
    static long indexBytesPeak() { return peakedIndexBytes; }

    /** Called once when a job is retired, not while it merely waits for a chunk. */
    void close() {
        positions = null;
        Arrays.fill(pages, null);
        release(reserved);
    }

    private long observe(BlockPos pos, RuleGroup group, BlockState state) {
        if (state.isAir()) return 0;
        // An unrestricted or empty census needs no second native matching context.
        if (probe == null) {
            probe = new MultiblockState(level, origin);
            access.enhanced$clear(probe);
        }
        // Like native testGlobal/testLayer, count the predicate before its extra IO/NBT condition.
        probe.getMatchContext().reset();
        probe.getGlobalCount().clear();
        probe.getLayerCount().clear();
        access.enhanced$update(probe, pos, group.trace);
        long mask = 0;
        for (int i = 0; i < group.rules.length; i++) if (group.rules[i].test.predicate.test(probe)) mask |= 1L << i;
        return mask;
    }

    private static void adjust(RuleGroup group, int layer, long mask, int amount) {
        for (; mask != 0; mask &= mask - 1) {
            Rule rule = group.rules[Long.numberOfTrailingZeros(mask)];
            rule.total += amount;
            rule.layer.addTo(layer, amount);
        }
    }

    int global(SimplePredicate test) {
        var rule = rules.get(test);
        return rule == null ? 0 : rule.total;
    }

    int layer(SimplePredicate test, int expandedLayer) {
        var rule = rules.get(test);
        return rule == null ? 0 : rule.layer.get(expandedLayer);
    }

    void seedGlobal(Object2IntOpenHashMap<SimplePredicate> preferred) {
        rules.forEach((test, count) -> {
            if (count.total != 0) preferred.put(test, count.total);
        });
    }

    void seedLayer(int expandedLayer, Object2IntOpenHashMap<SimplePredicate> preferred) {
        rules.forEach((test, count) -> {
            int present = count.layer.get(expandedLayer);
            if (present != 0) preferred.put(test, present);
        });
    }

    void begin() {
        inTransaction = true;
        paying = false;
    }

    /** Called for the transaction's primary and every captured secondary, deduplicated. */
    void touch(BlockPos pos) {
        int id = index(pos.asLong());
        if (id >= 0 && !staged.containsKey(id)) staged.put(id, new Pending(id, pos.immutable()));
    }

    boolean confirm(Predicate<BlockPos> ready) {
        if (invalidated != null) return false;
        for (Pending changed : staged.values()) {
            if (!ready.test(changed.pos)) {
                invalidated = "unloaded";
                return false;
            }
            var page = page(changed.id);
            int at = changed.id & PAGE_MASK, layer = page.layer[at];
            var group = groups.get(page.group[at]);
            changed.state = level.getBlockState(changed.pos);
            changed.mask = observe(changed.pos, group, changed.state);
            long deltaMask = changed.mask ^ page.present[at];
            for (; deltaMask != 0; deltaMask &= deltaMask - 1) {
                int bit = Long.numberOfTrailingZeros(deltaMask);
                var delta = deltas.computeIfAbsent(group.rules[bit], ignored -> new Delta());
                int amount = (changed.mask & (1L << bit)) == 0 ? -1 : 1;
                delta.total += amount;
                delta.layer.addTo(layer, amount);
            }
        }
        if (invalidated != null) return false;
        for (var entry : deltas.entrySet()) {
            var rule = entry.getKey();
            var delta = entry.getValue();
            if (exceeds(rule.total, delta.total, rule.test.maxCount)) return false;
            if (rule.test.maxLayerCount >= 0) for (var layer : delta.layer.int2IntEntrySet()) {
                int z = layer.getIntKey(), add = layer.getIntValue();
                if (exceeds(rule.layer.get(z), add, rule.test.maxLayerCount)) return false;
            }
        }
        return true;
    }

    static boolean exceeds(int existing, int delta, int maximum) {
        // Improve or retain existing over-cap configurations; never worsen one.
        return delta > 0 && maximum >= 0 && (long) existing + delta > maximum;
    }

    void paying() { paying = true; }

    void finish(boolean success) {
        if (success) for (Pending changed : staged.values()) {
            var page = page(changed.id);
            int at = changed.id & PAGE_MASK, layer = page.layer[at];
            var group = groups.get(page.group[at]);
            long before = page.present[at];
            adjust(group, layer, before & ~changed.mask, -1);
            adjust(group, layer, changed.mask & ~before, 1);
            page.present[at] = changed.mask;
        }
        staged.clear();
        deltas.clear();
        inTransaction = paying = false;
    }

    /** The tick subscription bit is not a block placement. Recheck the native finite predicate
     * anyway, so an unusual state-dependent predicate cannot keep a stale count. */
    boolean unchangedTickMask(BlockPos pos, BlockState live) {
        int id = index(pos.asLong());
        if (id < 0) return true;
        if (invalidated != null) return false;
        var page = page(id);
        int at = id & PAGE_MASK;
        var pending = inTransaction && paying ? staged.get(id) : null;
        long expected = pending != null ? pending.mask : page.present[at];
        return observe(pos, groups.get(page.group[at]), live) == expected;
    }

    void changed(long pos, BlockState state) {
        int id = index(pos);
        if (id < 0) return;
        // Approval-time external changes are never ours. After debit only the
        // recorded final state of a captured position may be our own notification.
        if (inTransaction && paying) {
            var pending = staged.get(id);
            if (pending != null && pending.state == state) return;
        }
        invalidated = "changed";
    }

    void chunkUnloaded(long chunk) {
        if (inspectedChunks.contains(chunk)) invalidated = "unloaded";
    }

    private record RuleGroup(int id, TraceabilityPredicate trace, Rule[] rules) {}

    private static final class Rule {
        final SimplePredicate test;
        final Int2IntOpenHashMap layer = new Int2IntOpenHashMap();
        int total;
        Rule(SimplePredicate test) { this.test = test; }
    }

    private static final class Delta {
        final Int2IntOpenHashMap layer = new Int2IntOpenHashMap();
        int total;
    }

    private static final class Page {
        final int[] layer = new int[PAGE_SIZE];
        final int[] group = new int[PAGE_SIZE];
        final long[] present = new long[PAGE_SIZE];
    }

    private static final class Pending {
        final int id;
        final BlockPos pos;
        long mask;
        BlockState state;
        Pending(int id, BlockPos pos) { this.id = id; this.pos = pos; }
    }

    /** Grow before the insert so a refused reservation cannot leave an index half mutated. */
    private static final class PositionIndex extends Long2IntOpenHashMap {
        PositionIndex() {
            super(INITIAL_INDEX_REQUEST, INDEX_LOAD);
            defaultReturnValue(-1);
        }
        int capacity() { return n; }
        int capacityForInsert() { return size < maxFill ? 0 : HashCommon.arraySize(size + 2, INDEX_LOAD); }
        void grow(int capacity) { super.rehash(capacity); }
        static long bytes(int capacity) { return (capacity + 1L) * (Long.BYTES + Integer.BYTES) + 128; }
    }
}

package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

/** Exercises the real paged ledger without constructing a server, controller or Forge.
 * No world or native predicate is used by the index and accounting paths below. */
public final class TerminalBuildCensusRegression {
    private static final int CAP = 131_072, SHIFT = 12;
    private static final long SLOT_BUDGET = 48L << 20, FULL = 5_246_092L;
    private static final long SUPER_SMELTER = 3_082_540L;
    private static final int[] MARKS = {0, 4095, 4096, 65_535, 65_536, 93_468, 98_303, 98_304, 98_305, 131_071};
    private int assertions;
    private final Class<TerminalBuildLimits> type = TerminalBuildLimits.class;
    private final Class<?> page = nested("Page"), group = nested("RuleGroup"), rule = nested("Rule"),
            pending = nested("Pending");
    private final Class<?> ruleArray = Array.newInstance(rule, 0).getClass();
    private final MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
    private final MethodHandle room = lookup.findVirtual(type, "roomForSite", MethodType.methodType(boolean.class));
    private final MethodHandle reserve = lookup.findVirtual(type, "reserve", MethodType.methodType(boolean.class, long.class));
    private final Field size = field(type, "size"), pages = field(type, "pages"),
            positions = field(type, "positions"), compiled = field(type, "compiled"), groups = field(type, "groups"),
            recorded = field(type, "staged"),
            pageLayer = field(page, "layer"), pageGroup = field(page, "group"), pageMask = field(page, "present"),
            mapKey = field(Long2IntOpenHashMap.class, "key"), mapSize = field(Long2IntOpenHashMap.class, "size"),
            mapMaxFill = field(Long2IntOpenHashMap.class, "maxFill"),
            ruleCount = field(rule, "total"), ruleLayers = field(rule, "layer"), pendingMask = field(pending, "mask");
    private final Constructor<?> ruleCtor = constructor(rule, SimplePredicate.class);
    private final Constructor<?> groupCtor = constructor(group, int.class, TraceabilityPredicate.class, ruleArray);

    private TerminalBuildCensusRegression() throws Exception {}

    public static int run() throws Exception {
        var test = new TerminalBuildCensusRegression();
        test.queueLimit();
        test.boundsAndConcurrency();
        test.reservationFailure();
        test.budgetRefusal();
        test.stageAndLargestRuleBit();
        test.check(TerminalBuildLimits.indexBytesHeld() == 0L, "all synthetic ledgers released");
        return test.assertions;
    }

    private void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        assertions++;
    }

    private static Class<?> nested(String name) throws ClassNotFoundException {
        return Class.forName(TerminalBuildLimits.class.getName() + "$" + name, false,
                TerminalBuildLimits.class.getClassLoader());
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        var f = type.getDeclaredField(name);
        if (!f.trySetAccessible()) throw new IllegalStateException("Test accessor not available: " + f);
        return f;
    }

    private static Constructor<?> constructor(Class<?> type, Class<?>... parameters) throws ReflectiveOperationException {
        var ctor = type.getDeclaredConstructor(parameters);
        if (!ctor.trySetAccessible()) throw new IllegalStateException("Test constructor not available: " + ctor);
        return ctor;
    }

    private TerminalBuildLimits ledger() {
        return new TerminalBuildLimits(null, BlockPos.ZERO, null);
    }

    private boolean reserveNext(TerminalBuildLimits owner) throws Exception {
        try {
            return (boolean) room.invokeExact(owner);
        } catch (Exception | Error failure) {
            throw failure;
        } catch (Throwable unexpected) {
            throw new AssertionError(unexpected);
        }
    }

    private static long key(int id) {
        return id == 0 ? 0L : BlockPos.asLong(-id, -17, -(id % 251));
    }

    private Long2IntOpenHashMap map(TerminalBuildLimits owner) throws IllegalAccessException {
        return (Long2IntOpenHashMap) positions.get(owner);
    }

    /** Run the actual allocator at every insertion and publish fixture occupancy directly
     * to its real primitive map. Terrain/predicate observations remain a Forge test. */
    private void occupy(TerminalBuildLimits owner, int count, boolean inspect) throws Exception {
        int nextMark = 0;
        Long2IntOpenHashMap index = null;
        for (int id = 0; id < count; id++) {
            size.setInt(owner, id);
            if (!reserveNext(owner)) throw new AssertionError("refused in-range site " + id);
            if (index == null) index = map(owner);
            if (index.put(key(id), id) != -1) throw new AssertionError("coordinate alias at " + id);
            if (inspect && nextMark < MARKS.length && id == MARKS[nextMark]) {
                var activePage = Array.get(pages.get(owner), id >>> SHIFT);
                var row = (int[]) pageLayer.get(activePage);
                var kind = (int[]) pageGroup.get(activePage);
                var masks = (long[]) pageMask.get(activePage);
                check(row.length == 4096 && kind.length == 4096 && masks.length == 4096,
                        "page width at " + id);
                row[id & 4095] = 200_000 + id;
                kind[id & 4095] = id;
                masks[id & 4095] = Long.MIN_VALUE;
                nextMark++;
                if (id == 93_468) check(TerminalBuildLimits.indexBytesHeld() == SUPER_SMELTER,
                        "real 93,469-site template does not use expected compact reservation");
            }
        }
        size.setInt(owner, count);
        if (!inspect) return;
        check(nextMark == MARKS.length, "all physical growth boundaries exercised");
        for (int id : MARKS) {
            var activePage = Array.get(pages.get(owner), id >>> SHIFT);
            check(((int[]) pageLayer.get(activePage))[id & 4095] == 200_000 + id
                    && ((int[]) pageGroup.get(activePage))[id & 4095] == id
                    && ((long[]) pageMask.get(activePage))[id & 4095] == Long.MIN_VALUE,
                    "page entry retained across expansion: " + id);
            check(index.get(key(id)) == id, "stored index survives map growth for " + id);
        }
        var negative = BlockPos.of(key(CAP - 1));
        check(index.get(0L) == 0 && negative.getX() == -(CAP - 1) && negative.getY() == -17
                && negative.getZ() < 0, "packed zero and negative coordinate round trip");
        check(index.get(key(CAP)) == -1, "unseen coordinate is not an existing slot");
    }

    private void queueLimit() throws Exception {
        try (var bytes = type.getResourceAsStream("TerminalBuildTasks.class")) {
            check(bytes != null, "production queue bytecode present");
            var queue = new ClassNode();
            new ClassReader(bytes).accept(queue, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            check(queue.fields.stream().anyMatch(f -> f.name.equals("MAX_JOBS") && Integer.valueOf(8).equals(f.value)),
                    "concurrency test matches production eight-job ceiling");
        }
    }

    @SuppressWarnings("unchecked")
    private void boundsAndConcurrency() throws Exception {
        check(TerminalBuildLimits.indexBytesHeld() == 0L, "no pre-existing reservation");
        var live = new ArrayList<TerminalBuildLimits>();
        try {
            var first = ledger();
            live.add(first);
            check(map(first) == null && Array.get(pages.get(first), 0) == null, "no full-size preallocation");
            occupy(first, CAP, true);
            check(TerminalBuildLimits.indexBytesHeld() == FULL, "131072 live slot allowance");

            // Drive the real hard capacity check, not only roomForSite's valid-index precondition.
            // A valid non-EMPTY rule-group token is enough to enter the capacity branch with a null world.
            var known = (IdentityHashMap<TraceabilityPredicate, Object>) compiled.get(first);
            var one = Array.newInstance(rule, 1);
            Array.set(one, 0, ruleCtor.newInstance(new Object[]{null}));
            known.put(null, groupCtor.newInstance(0, null, one));
            check(!first.record(BlockPos.of(key(CAP)), 0, null) && "limits".equals(first.invalidated())
                            && map(first).get(key(CAP)) == -1 && TerminalBuildLimits.indexBytesHeld() == FULL,
                    "131073rd site refused before world, index or allocation");

            // Concurrent jobs are retained on one server thread, not eight parallel writers.
            for (int i = 1; i < 8; i++) {
                var el = ledger();
                live.add(el);
                occupy(el, CAP, false);
                check(TerminalBuildLimits.indexBytesHeld() == FULL * (i + 1L), "concurrent budget " + (i + 1));
            }
            check(TerminalBuildLimits.indexBytesPeak() > FULL * 8
                            && TerminalBuildLimits.indexBytesPeak() <= SLOT_BUDGET,
                    "growth peak counts both tables but stays in the array budget");
        } finally {
            for (var owner : live.reversed()) owner.close();
        }
        check(TerminalBuildLimits.indexBytesHeld() == 0L, "eight jobs return all reservation");
    }

    private void reservationFailure() throws Exception {
        var owner = ledger();
        try {
            check(reserveNext(owner), "initial partial reservation");
            var index = map(owner);
            index.put(0L, 0);
            size.setInt(owner, 4096); // next call will want both a new page and table
            Object realKeys = mapKey.get(index);
            int realSize = mapSize.getInt(index);
            var before = TerminalBuildLimits.indexBytesHeld();
            try {
                // Test-only injected exception in fastutil rehash after production reserve().
                // This neither exhausts the process heap nor modifies production classes.
                mapSize.setInt(index, mapMaxFill.getInt(index));
                mapKey.set(index, null);
                try {
                    reserveNext(owner);
                    throw new AssertionError("growth fault did not fire");
                } catch (NullPointerException injected) {
                    check(TerminalBuildLimits.indexBytesHeld() == before
                                    && Array.get(pages.get(owner), 1) == null && map(owner) == index,
                            "failed rehash returns newly reserved map and page, not the still-live old table");
                }
            } finally {
                mapKey.set(index, realKeys);
                mapSize.setInt(index, realSize);
            }
            check(reserveNext(owner) && Array.get(pages.get(owner), 1) != null, "retry after failure can acquire page");
        } finally {
            owner.close();
            owner.close();
        }
        check(TerminalBuildLimits.indexBytesHeld() == 0L, "abandonment releases once");
    }

    private void budgetRefusal() throws Exception {
        var modelPressure = ledger();
        var candidate = ledger();
        try {
            // Model bytes already reserved by unrelated active ledgers without
            // allocating process-wide memory or changing the production limit.
            boolean held = (boolean) reserve.invokeExact(modelPressure, SLOT_BUDGET);
            check(held && TerminalBuildLimits.indexBytesHeld() == SLOT_BUDGET, "test reservation reached live cap");
            check(!reserveNext(candidate) && map(candidate) == null && Array.get(pages.get(candidate), 0) == null
                            && TerminalBuildLimits.indexBytesHeld() == SLOT_BUDGET,
                    "global pressure refuses before any page, index or partial debit");
            modelPressure.close();
            check(reserveNext(candidate) && map(candidate) != null, "reserved memory becomes available again");
        } catch (Exception | Error failure) {
            throw failure;
        } catch (Throwable unexpected) {
            throw new AssertionError(unexpected);
        } finally {
            candidate.close();
            modelPressure.close();
        }
    }

    @SuppressWarnings("unchecked")
    private void stageAndLargestRuleBit() throws Exception {
        var owner = ledger();
        try {
            occupy(owner, 2, false);
            var members = Array.newInstance(rule, 64);
            for (int i = 0; i < 64; i++) Array.set(members, i, ruleCtor.newInstance(new Object[]{null}));
            ((List<Object>) groups.get(owner)).add(groupCtor.newInstance(0, null, members));
            var layer = 200_001;
            var later = Array.get(pages.get(owner), 0);
            ((int[]) pageLayer.get(later))[0] = layer;
            ((int[]) pageLayer.get(later))[1] = layer + 1;
            var staged = (Int2ObjectLinkedOpenHashMap<Object>) recorded.get(owner);

            owner.begin();
            owner.touch(BlockPos.ZERO);
            owner.touch(BlockPos.ZERO);
            owner.touch(BlockPos.of(key(1)));
            check(staged.size() == 2, "duplicate Forge capture visits stage once");
            long mask = Long.MIN_VALUE | 1L;
            pendingMask.setLong(staged.get(0), mask);
            pendingMask.setLong(staged.get(1), Long.MIN_VALUE);
            owner.finish(false);
            check(((long[]) pageMask.get(later))[0] == 0L && ((long[]) pageMask.get(later))[1] == 0L
                            && staged.isEmpty() && ruleCount.getInt(Array.get(members, 63)) == 0,
                    "denied transaction does not change either actual count");

            owner.begin();
            owner.touch(BlockPos.ZERO);
            owner.touch(BlockPos.of(key(1)));
            pendingMask.setLong(staged.get(0), mask);
            pendingMask.setLong(staged.get(1), Long.MIN_VALUE);
            owner.finish(true);
            var highest = Array.get(members, 63);
            var counts = (Int2IntOpenHashMap) ruleLayers.get(highest);
            check(ruleCount.getInt(highest) == 2 && counts.get(layer) == 1 && counts.get(layer + 1) == 1
                            && ruleCount.getInt(Array.get(members, 0)) == 1
                            && ruleCount.getInt(Array.get(members, 62)) == 0,
                    "bit63 plus bit0 counted independently across full-width layer IDs");
            owner.begin();
            owner.touch(BlockPos.ZERO);
            pendingMask.setLong(staged.get(0), 1L);
            owner.finish(true);
            check(ruleCount.getInt(highest) == 1 && counts.get(layer) == 0 && counts.get(layer + 1) == 1,
                    "negative bit63 delta leaves another layer occupied");

            check(TerminalBuildLimits.exceeds(1, 1, 1) && TerminalBuildLimits.exceeds(0, 1, 0)
                            && TerminalBuildLimits.exceeds(0, 2, 1) && !TerminalBuildLimits.exceeds(2, -1, 1)
                            && TerminalBuildLimits.exceeds(Integer.MAX_VALUE, 1, Integer.MAX_VALUE),
                    "physical cap understates neither old occupancy nor an aggregate/overflow");
            owner.begin();
            owner.touch(BlockPos.ZERO);
            owner.paying();
            owner.changed(0L, null);
            check(owner.invalidated() == null, "own recorded commit notification does not invalidate");
            owner.changed(key(1), null);
            check("changed".equals(owner.invalidated()), "external finite position invalidates census");
            owner.finish(false);
        } finally {
            owner.close();
        }
    }
}

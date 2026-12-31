package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEFluidKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.material.Fluids;
import appeng.api.storage.MEStorage;
import com.gtl.enhancedcore.integration.ae2.AeExactOutputBuffer;
import com.gtl.enhancedcore.integration.ae2.AeFairRefunds;
import com.gtl.enhancedcore.integration.ae2.WidePendingOutputs;
import com.sun.management.ThreadMXBean;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/** Identical entry point for 7.8.17 and the candidate. Real poweredInsert, isolated storage and energy. */
public final class LateGameRefundCheck {
    private static final IActionSource SOURCE = IActionSource.empty();
    private static final int TYPES = 10_000;
    private static final int ROUNDS = 15;

    private LateGameRefundCheck() {}

    public static Map<String, Object> run() {
        String version = ModList.get().getModContainerById("gtl_enhancedcore").orElseThrow()
                .getModInfo().getVersion().toString();
        boolean baseline = AeExactOutputBuffer.class.getSuperclass().equals(Object2LongOpenHashMap.class);
        var report = new LinkedHashMap<String, Object>();
        report.put("version", version);
        report.put("baseline", baseline);
        report.put("implementation", AeExactOutputBuffer.class.getSuperclass().getName());
        var keys = new AEKey[TYPES];
        for (int i = 0; i < TYPES; i++) {
            var stack = new ItemStack(Items.IRON_INGOT);
            stack.getOrCreateTag().putInt("audit_id", i);
            keys[i] = AEItemKey.of(stack);
        }
        var sink = new Sink();
        sink.cap = 0;
        var warm = buffer(keys, 16);
        for (int i = 0; i < 4096; i++) AeFairRefunds.refund(warm, sink.grid, SOURCE);
        for (int i = 0; i < 5; i++) AeFairRefunds.refund(buffer(keys, TYPES), sink.grid, SOURCE);
        report.put("reject1", measure(keys, 1, 1024, sink));
        report.put("reject2", measure(keys, 2, 1024, sink));
        report.put("reject10000", measure(keys, TYPES, 1, sink));
        report.put("conservation", drain(keys, new AeExactOutputBuffer()));
        report.put("fallback", drain(Arrays.copyOf(keys, 80), new Object2LongOpenHashMap<>()));
        report.put("sameKeyRemainder", callback(keys, baseline));
        var replaced = buffer(keys, 1);
        var replacementSink = new Sink();
        replacementSink.cap = 23;
        replacementSink.callback = () -> {
            replaced.clear();
            replaced.addAmount(keys[0], 23L);
        };
        check(AeFairRefunds.refund(replaced, replacementSink.grid, SOURCE)
                && replacementSink.receipts.get(keys[0]) == 23L, "Replacement transfer");
        report.put("clearAndRefillRemainder", replaced.getLong(keys[0]));
        if (!baseline) check(replaced.getLong(keys[0]) == 23L, "New stock debited for previous transfer");
        if (!baseline) {
            report.put("blockedKinds", blockedKinds(keys));
            checkSparseAndWide(keys);
            report.put("sparseRehashReentryAndWide", true);
        }
        return report;
    }

    private static AeExactOutputBuffer buffer(AEKey[] keys, int count) {
        var buffer = new AeExactOutputBuffer();
        for (int i = 0; i < count; i++) buffer.put(keys[i], 23L);
        return buffer;
    }

    // With a large queue the first five denials are the hot spot. Populate a fresh
    // queue outside each timed region, or the baseline's saved tail hides its cost.
    private static Map<String, Object> measure(AEKey[] keys, int count, int iterations, Sink sink) {
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        boolean measured = bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled();
        long id = Thread.currentThread().threadId();
        long[] times = new long[ROUNDS];
        long[] bytes = new long[ROUNDS];
        int attempts = Math.min(5, count);
        for (int round = 0; round < ROUNDS; round++) {
            var pending = buffer(keys, count);
            sink.attempts = 0;
            long before = measured ? bean.getThreadAllocatedBytes(id) : 0;
            long start = System.nanoTime();
            for (int i = 0; i < iterations; i++) AeFairRefunds.refund(pending, sink.grid, SOURCE);
            times[round] = (System.nanoTime() - start) / iterations;
            bytes[round] = measured ? (bean.getThreadAllocatedBytes(id) - before) / iterations : -1;
            check(sink.attempts == attempts * iterations && sink.receipts.isEmpty() && pending.size() == count,
                    "rejection budget");
            for (int i = 0; i < count; i++) check(pending.getLong(keys[i]) == 23, "rejection balance");
        }
        Arrays.sort(times);
        Arrays.sort(bytes);
        return Map.of("keys", count, "simulationsPerCall", attempts, "rounds", ROUNDS, "callsPerRound", iterations,
                "medianNsPerCall", times[ROUNDS / 2], "medianBytesPerCall", bytes[ROUNDS / 2]);
    }

    private static Map<String, Object> drain(AEKey[] keys, Object2LongOpenHashMap<AEKey> pending) {
        var sink = new Sink();
        sink.unique = new HashSet<>();
        for (AEKey key : keys) pending.put(key, 23L);
        check(!AeFairRefunds.refund(pending, null, SOURCE), "offline refund");
        boolean first = AeFairRefunds.refund(pending, sink.grid, SOURCE);
        check(!first && sink.attempts == 5 && sink.unique.size() == 5,
                "first five denials, attempts=" + sink.attempts + ", distinct=" + sink.unique.size());
        // Keep rejecting the five actual first offers without assuming keySet order.
        sink.denied.addAll(sink.unique);
        sink.cap = 23;
        int calls = 1;
        while (pending.size() > 5 && calls < 512) {
            sink.attempts = 0;
            sink.unique.clear();
            boolean moved = AeFairRefunds.refund(pending, sink.grid, SOURCE);
            if (calls == 1) check(moved, "starved sixth key");
            check(sink.attempts <= 64, "attempt budget");
            calls++;
        }
        check(pending.size() == 5 && sink.receipts.size() == keys.length - 5, "starvation behind denied keys");
        sink.denied.clear();
        for (int i = 0; i < 16 && !pending.isEmpty(); i++) {
            sink.unique.clear();
            AeFairRefunds.refund(pending, sink.grid, SOURCE);
            calls++;
        }
        check(pending.isEmpty(), "failed to resume");
        for (AEKey key : keys) check(sink.receipts.getOrDefault(key, 0L) == 23L, "per-key balance");
        return Map.of("keys", keys.length, "delivered", keys.length * 23L, "calls", calls);
    }

    private static long callback(AEKey[] keys, boolean baseline) {
        var pending = buffer(keys, 1);
        var sink = new Sink();
        sink.cap = 23;
        sink.callback = () -> {
            pending.addAmount(keys[0], 3L);
            if (!baseline) {
                check(!AeFairRefunds.refund(pending, sink.grid, SOURCE), "recursive insertion");
                for (int i = 1; i < 512; i++) pending.addAmount(keys[i], 11L);
            }
        };
        check(AeFairRefunds.refund(pending, sink.grid, SOURCE), "callback did not run");
        long left = pending.getLong(keys[0]);
        check(sink.receipts.get(keys[0]) == 23L, "callback receipts");
        if (!baseline) {
            check(left == 3L && pending.size() == 512 && sink.attempts == 1, "callback lost stock on rehash");
            for (int i = 1; i < 512; i++) check(pending.getLong(keys[i]) == 11L, "callback stock");
        }
        return left;
    }

    private static void checkSparseAndWide(AEKey[] keys) {
        var sink = new Sink();
        sink.cap = 7;
        var pending = buffer(keys, 8192);
        // Entry-iterator deletion leaves the large fastutil table in place.
        var iterator = pending.object2LongEntrySet().fastIterator();
        while (iterator.hasNext()) {
            iterator.next();
            iterator.remove();
        }
        BigInteger huge = BigInteger.ONE.shiftLeft(80).add(BigInteger.TEN);
        pending.addAmount(keys[0], huge);
        for (int i = 0; i < 32 && sink.attempts == 0; i++) AeFairRefunds.refund(pending, sink.grid, SOURCE);
        check(sink.attempts == 1 && huge.subtract(BigInteger.valueOf(7)).equals(pending.wideAmount(keys[0])),
                "sparse table or exact debit");
        pending.clear();
        sink.callback = () -> {
            pending.clear();
            pending.addAmount(keys[0], 5L);
        };
        pending.addAmount(keys[0], 5L);
        check(AeFairRefunds.refund(pending, sink.grid, SOURCE) && pending.getLong(keys[0]) == 5L,
                "clear and refill");
        var wide = new WidePendingOutputs();
        wide.put(keys[1], new Int128(23));
        sink.callback = () -> {
            check(!wide.flush(sink.grid, SOURCE, 64), "recursive wide insertion");
            wide.put(keys[1], new Int128(26));
        };
        check(wide.flush(sink.grid, SOURCE, 64) && sink.receipts.get(keys[1]) == 23L
                && wide.get(keys[1]).longValue() == 3L, "wide callback stock");
        wide.clear();
        wide.put(keys[2], Int128.fromBigInteger(huge));
        check(wide.flush(sink.grid, SOURCE, 2)
                && huge.subtract(BigInteger.valueOf(14)).equals(wide.get(keys[2]).toBigInteger()), "wide split");
    }

    private static int blockedKinds(AEKey[] keys) {
        int checks = 0;
        for (boolean refuseItems : new boolean[]{true, false}) {
            var sink = new Sink();
            sink.cap = 100;
            var normal = new AeExactOutputBuffer();
            var wide = new WidePendingOutputs();
            for (int i = 1; i <= 1200; i++) {
                var tag = new CompoundTag();
                tag.putInt("source", i);
                AEKey denied = refuseItems ? keys[i] : AEFluidKey.of(Fluids.WATER, tag);
                sink.denied.add(denied);
                normal.addAmount(denied, 2L);
                wide.put(denied, new Int128(2L));
            }
            AEKey open = refuseItems ? AEFluidKey.of(Fluids.WATER) : keys[0];
            check(!AeFairRefunds.refund(normal, sink.grid, SOURCE) && !wide.flush(sink.grid, SOURCE, 64), "wrong acceptance");
            normal.addAmount(open, 7L);
            wide.put(open, new Int128(11L));
            check(AeFairRefunds.refund(normal, sink.grid, SOURCE) && wide.flush(sink.grid, SOURCE, 64)
                    && sink.receipts.getOrDefault(open, 0L) == 18L, "opposite type starved");
            check(normal.size() == 1200 && wide.size() == 1200, "refused key disappeared");
            sink.denied.clear();
            for (int i = 0; i < 300 && (!normal.isEmpty() || !wide.isEmpty()); i++) {
                AeFairRefunds.refund(normal, sink.grid, SOURCE);
                wide.flush(sink.grid, SOURCE, 64);
            }
            check(normal.isEmpty() && wide.isEmpty() && sink.receipts.size() == 1201, "restoration not drained");
            for (var entry : sink.receipts.entrySet())
                check(entry.getValue() == (entry.getKey().equals(open) ? 18L : 4L), "receipt balance");
            checks += 2;
        }
        return checks;
    }

    private static final class Sink {
        final Set<AEKey> denied = new HashSet<>();
        final Map<AEKey, Long> receipts = new HashMap<>();
        final IGrid grid;
        Set<AEKey> unique;
        int attempts;
        long cap;
        Runnable callback;

        Sink() {
            var storage = mock(MEStorage.class, (method, args) -> {
                if (!method.equals("insert")) throw new AssertionError(method);
                AEKey key = (AEKey) args[0];
                if (args[2] == Actionable.SIMULATE) {
                    attempts++;
                    if (unique != null) check(unique.add(key), "duplicate key in a single refund");
                }
                if (cap == 0 || denied.contains(key)) return 0L;
                long amount = Math.min(cap, (Long) args[1]);
                if (args[2] == Actionable.MODULATE) {
                    receipts.merge(key, amount, Long::sum);
                    Runnable action = callback;
                    callback = null;
                    if (action != null) action.run();
                }
                return amount;
            });
            var service = mock(IStorageService.class, (method, args) -> storage);
            var energy = mock(IEnergyService.class, (method, args) -> args[0]);
            grid = mock(IGrid.class, (method, args) -> switch (method) {
                case "getStorageService" -> service;
                case "getEnergyService" -> energy;
                default -> throw new AssertionError(method);
            });
        }
    }

    private static <T> T mock(Class<T> type, BiFunction<String, Object[], Object> handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (self, method, args) -> handler.apply(method.getName(), args)));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

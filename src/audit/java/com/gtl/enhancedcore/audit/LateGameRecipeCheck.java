package com.gtl.enhancedcore.audit;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.gregtechceu.gtceu.api.recipe.lookup.AbstractMapIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.GTRecipeLookup;
import com.gregtechceu.gtceu.api.recipe.lookup.MapFluidIngredient;
import com.gregtechceu.gtceu.api.recipe.lookup.MapItemStackIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvSlotAccess;
import com.gtl.enhancedcore.mixin.processreview.BufferSortAccess;
import com.gtl.enhancedcore.mixin.processreview.SlotProgramAccess;
import com.gtladd.gtladditions.api.machine.IWidePatternSlot;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.gtlcore.gtlcore.api.capability.IMERecipeHandler;
import org.gtlcore.gtlcore.api.machine.trait.IRecipeCapabilityMachine;
import org.gtlcore.gtlcore.api.machine.trait.MEPatternRecipeHandlePart;
import org.gtlcore.gtlcore.common.item.VirtualIngredientBehavior;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

/** One real holder lookup per operation. Only the controller's part list is supplied by the fixture. */
final class LateGameRecipeCheck {
    private static final Item[] MATERIALS = {Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT,
            Items.REDSTONE, Items.COAL, Items.QUARTZ, Items.FLINT};
    private static volatile int observed;
    private LateGameRecipeCheck() {}

    static Map<String, Object> run(MEPatternBufferPartMachine normal, MESuperPatternBufferPartMachine wide,
                                   ServerPlayer player) throws Exception {
        var report = new LinkedHashMap<String, Object>();
        report.put("mergedHook", Arrays.stream(GTRecipeLookup.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("enhancedcore$groupPatternSlots")));
        report.put("normalSlots", LateGameContracts.slotMemory(normal.getInternalInventory()));
        report.put("superSlots", LateGameContracts.slotMemory(wide.getInternalInventory()));
        report.put("normal", exercise(new Fixture(normal, player), 72));
        report.put("super", exercise(new Fixture(wide, player), 1800));
        return report;
    }

    /** Dedicated load machines stay populated for the caller's tick loop. No edits in the measured action. */
    static Runnable load(MEPatternBufferPartMachine machine, int activeSlots, ServerPlayer player) throws Exception {
        var fixture = new Fixture(machine, player);
        fixture.populate(activeSlots);
        var query = new Query(MEPatternRecipeHandlePart.of(machine), activeSlots);
        query.run();
        return query;
    }

    private static Map<String, Object> exercise(Fixture fixture, int capacity) throws Exception {
        require(fixture.capacity == capacity, "unexpected enabled capacity " + fixture.capacity);
        var report = new LinkedHashMap<String, Object>();
        var stack = MapItemStackIngredient.class.getDeclaredField("stack");
        stack.setAccessible(true);
        var machine = fixture.machine;
        try {
            for (int count : new int[]{0, 1, 32, capacity}) {
                fixture.populate(count);
                var actual = new Query(MEPatternRecipeHandlePart.of(machine), count);
                var original = new Query(delegated(machine), count);
                int keys = compare(original, actual, stack);
                var sample = new LinkedHashMap<String, Object>();
                sample.put("candidateRows", count);
                sample.put("ingredientKeys", keys);
                sample.put("measured", measure(actual, count));
                report.put(Integer.toString(count), sample);
                if (count == 32) report.put("mixed", mixed(fixture, stack));
            }
        } finally {
            fixture.clear();
        }
        return report;
    }

    private static Map<String, Object> mixed(Fixture fixture, Field stack) throws Exception {
        var machine = fixture.machine;
        int last = fixture.capacity - 1;
        var itemStock = machine.getSharedCatalystInventory();
        var fluidStock = machine.getSharedCatalystTank();
        var cached = ((BufferSortAccess) machine).enhancedcore$recipeCached();
        var originalItem = itemStock.getStackInSlot(0);
        var originalFluid = fluidStock.getFluidInTank(0);
        var slot = (SlotProgramAccess) fixture.slots[last];
        var program = slot.enhancedcore$localProgramCache();
        var one = MEPatternRecipeHandlePart.of(machine);
        var reference = delegated(machine);
        int keys;
        boolean stockReordered;
        try {
            cached[0] = true;
            itemStock.setStackInSlot(0, new ItemStack(Items.DIAMOND, 3));
            fluidStock.setFluidInTank(0, FluidStack.create(Fluids.LAVA, 900));
            itemStock.onContentsChanged();
            fluidStock.onContentsChanged();
            program.setCircuitCache(7);
            var tag = new CompoundTag();
            tag.putString("batch", "late");
            fixture.add.invoke(fixture.slots[last], AEFluidKey.of(Fluids.WATER, tag), 71L);
            var marked = new ItemStack(Items.BOOK);
            marked.setTag(tag.copy());
            var key = AEItemKey.of(marked);
            var huge = BigInteger.ONE.shiftLeft(80).add(BigInteger.TEN);
            if (fixture.slots[last] instanceof IWidePatternSlot wide)
                wide.wideInputs().put(key, Int128.fromBigInteger(huge));
            else fixture.add.invoke(fixture.slots[last], key, 9L);
            // Exercise rehashing with many variants of the same item and fluid. This is outside the timed run.
            for (int i = 0; i < 64; i++) {
                var sample = new CompoundTag();
                sample.putInt("variant", i);
                fixture.add.invoke(fixture.slots[last], AEItemKey.of(Items.PAPER, sample), 13L + i);
                fixture.add.invoke(fixture.slots[last], AEFluidKey.of(Fluids.WATER, sample), 1000L + i);
            }
            fixture.add.invoke(fixture.slots[last], AEItemKey.of(VirtualIngredientBehavior.wrap(new ItemStack(Items.EMERALD))), 1L);
            require(!slot.enhancedcore$inFlightItems().isEmpty() && !machine.getCircuitForRecipe(last).isEmpty(),
                    "virtual supply or circuit missing");
            stockReordered = LateGameContracts.mixedSlot(fixture.slots[last]);
            keys = compare(new Query(reference, 31), new Query(one, 31), stack);
            var reversed = MEPatternRecipeHandlePart.of(machine);
            var reversedReference = delegated(machine);
            reverse(reversed);
            reverse(reversedReference);
            compare(new Query(reversedReference, 31), new Query(reversed, 31), stack);
            if (machine instanceof MESuperPatternBufferPartMachine) {
                var state = IvBuffers.state(machine);
                String owner = state.owner;
                try {
                    state.owner = "late-check";
                    compare(new Query(reference, 0), new Query(one, 0), stack);
                } finally { state.owner = owner; }
                var wide = (IWidePatternSlot) fixture.slots[last];
                require(huge.equals(wide.wideInputs().get(key).toBigInteger()), "lookup mutated 128-bit stock");
            }
        } finally {
            cached[0] = false;
            itemStock.setStackInSlot(0, originalItem);
            fluidStock.setFluidInTank(0, originalFluid);
            itemStock.onContentsChanged();
            fluidStock.onContentsChanged();
            program.clearAllCaches();
            ((IvSlotAccess) fixture.slots[last]).iv$discardStock();
        }
        // A change in the same tick must invalidate the old input set. No pattern is removed.
        compare(new Query(reference, 31), new Query(one, 31), stack);
        fixture.add.invoke(fixture.slots[last], AEFluidKey.of(Fluids.WATER), 500L);
        compare(new Query(reference, 32), new Query(one, 32), stack);
        ((IvSlotAccess) fixture.slots[last]).iv$discardStock();
        fixture.addStock(last);
        compare(new Query(reference, 32), new Query(one, 32), stack);
        return Map.of("keys", keys, "cachedRows", 31, "restoredRows", 32, "reversed", true, "stockReordered", stockReordered,
                "fluidOnly", true, "ivChecked", machine instanceof MESuperPatternBufferPartMachine,
                "wideStockChecked", machine instanceof MESuperPatternBufferPartMachine);
    }

    private static void reverse(MEPatternRecipeHandlePart part) {
        var handlers = part.getMERecipeHandlers();
        var item = handlers[0];
        handlers[0] = handlers[1];
        handlers[1] = item;
    }

    private static MEPatternRecipeHandlePart delegated(MEPatternBufferPartMachine machine) {
        var pair = machine.getMERecipeHandlerTraits();
        return new MEPatternRecipeHandlePart(machine.getMETrait(), forward(pair.left()), forward(pair.right()));
    }

    /** The identity guard must leave forwarding handlers on Core's original grouping path. */
    @SuppressWarnings("unchecked")
    private static <T extends Predicate<S>, S> IMERecipeHandler<T, S> forward(IMERecipeHandler<T, S> handler) {
        return (IMERecipeHandler<T, S>) Proxy.newProxyInstance(IMERecipeHandler.class.getClassLoader(),
                new Class<?>[]{IMERecipeHandler.class}, (proxy, method, args) -> method.invoke(handler, args));
    }

    private static final class Fixture {
        final MEPatternBufferPartMachine machine;
        final int capacity;
        final Object[] slots;
        final Method add;
        final boolean[] used;

        Fixture(MEPatternBufferPartMachine machine, ServerPlayer player) throws Exception {
            require(machine.getLevel() == player.serverLevel() && player.serverLevel().getServer().isSameThread(),
                    "expected a placed buffer on the server thread");
            this.machine = machine;
            capacity = PatternBufferAccess.usableSlots(machine);
            slots = machine.getInternalInventory();
            add = slots.getClass().getComponentType().getMethod("add", AEKey.class, long.class);
            used = new boolean[capacity];
            var inventory = machine.getTerminalPatternInventory();
            for (int i = 0; i < capacity; i++) {
                require(inventory.getStackInSlot(i).isEmpty() && !((IvSlotAccess) slots[i]).iv$hasStock(),
                        "fixture must start empty");
            }
        }

        // The selected sets are nested for 0 -> 1 -> 32 -> full. Keep existing slots untouched.
        void populate(int count) throws Exception {
            require(count >= 0 && count <= capacity, "bad active count " + count);
            var inventory = machine.getTerminalPatternInventory();
            PatternBufferAccess.run(machine, () -> {
                for (int i = 0; i < count; i++) {
                    int index = count == 1 ? capacity - 1 : i * (capacity - 1) / (count - 1);
                    if (used[index]) continue;
                    used[index] = true;
                    var material = new GenericStack(AEItemKey.of(MATERIALS[index % MATERIALS.length]), index + 1L);
                    var inputs = index % 3 == 0
                            ? new GenericStack[]{material, new GenericStack(AEFluidKey.of(Fluids.WATER), index + 1000L)}
                            : new GenericStack[]{material};
                    var output = new GenericStack(AEItemKey.of(Items.IRON_NUGGET), index + 1L);
                    inventory.setItemDirect(index, PatternDetailsHelper.encodeProcessingPattern(inputs, new GenericStack[]{output}));
                }
            });
            for (int i = 0; i < capacity; i++) {
                if (used[i] && !((IvSlotAccess) slots[i]).iv$hasStock()) addStock(i);
            }
        }

        void addStock(int index) throws Exception {
            add.invoke(slots[index], AEItemKey.of(MATERIALS[index % MATERIALS.length]), index + 1L);
            if (index % 3 == 0) add.invoke(slots[index], AEFluidKey.of(Fluids.WATER), index + 1000L);
        }

        void clear() {
            var inventory = machine.getTerminalPatternInventory();
            PatternBufferAccess.run(machine, () -> {
                for (int i = 0; i < capacity; i++) {
                    if (!used[i]) continue;
                    ((IvSlotAccess) slots[i]).iv$discardStock();
                    inventory.setItemDirect(i, ItemStack.EMPTY);
                }
            });
        }
    }

    private static final class Query implements Runnable {
        final MethodHandle lookup;
        final int expected;

        Query(MEPatternRecipeHandlePart part, int expected) throws Exception {
            this.expected = expected;
            var parts = List.of(part);
            var holder = Proxy.newProxyInstance(IRecipeCapabilityMachine.class.getClassLoader(),
                    new Class<?>[]{IRecipeCapabilityMachine.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "getMEPatternRecipeHandleParts" -> parts;
                        case "getNormalRecipeHandlePart" -> List.of();
                        case "isDistinct" -> true;
                        case "emptyRecipeHandlePart" -> false;
                        default -> throw new AssertionError(method);
                    });
            var method = GTRecipeLookup.class.getDeclaredMethod("gtlCore$fromHolder", IRecipeCapabilityMachine.class);
            method.setAccessible(true);
            lookup = MethodHandles.lookup().unreflect(method)
                    .bindTo(GTRecipeTypes.ASSEMBLER_RECIPES.getLookup()).bindTo(holder);
        }

        @SuppressWarnings("unchecked")
        List<List<AbstractMapIngredient>> read() {
            try {
                var result = (List<List<AbstractMapIngredient>>) lookup.invokeExact();
                if (result.size() != expected)
                    throw new AssertionError("expected " + expected + " candidates, got " + result.size());
                return result;
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new AssertionError("holder query failed", e);
            }
        }

        @Override
        public void run() {
            var rows = read();
            observed = rows.isEmpty() ? 0 : rows.size() ^ rows.getLast().getLast().hashCode();
        }
    }

    private static int compare(Query reference, Query target, Field stack) throws Exception {
        var before = reference.read();
        var after = target.read();
        require(before.size() == after.size(), "candidate count changed");
        int keys = 0;
        for (int i = 0; i < before.size(); i++) {
            var expected = before.get(i);
            var actual = after.get(i);
            require(!actual.isEmpty() && actual.size() == expected.size(), "ingredient count changed");
            for (int j = 0; j < expected.size(); j++) {
                var x = expected.get(j);
                var y = actual.get(j);
                if (x.getClass() != y.getClass() || x.hashCode() != y.hashCode()
                        || x.isSpecialIngredient() != y.isSpecialIngredient() || !matches(x, y, stack))
                    throw new AssertionError("ingredient mismatch at row " + i + ", key " + j + ": " + x + " / " + y);
                keys++;
            }
        }
        return keys;
    }

    // GT item matching is asymmetric for recipe and inventory keys. Compare two inventory keys by their stacks.
    private static boolean matches(AbstractMapIngredient a, AbstractMapIngredient b, Field stack) throws Exception {
        if (a instanceof MapItemStackIngredient) return ItemStack.matches((ItemStack) stack.get(a), (ItemStack) stack.get(b));
        if (a instanceof MapFluidIngredient x && b instanceof MapFluidIngredient y)
            return x.fluid == y.fluid && Objects.equals(x.tag, y.tag);
        return a.equals(b);
    }

    private record Sample(long nanos, long bytes) {}

    private static Map<String, Long> measure(Query query, int active) {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        int repeats = active > 128 ? 1 : active > 1 ? 4 : 64;
        int warmup = 2 * repeats;
        for (int i = 0; i < warmup; i++) query.run();
        var samples = new Sample[5];
        for (int s = 0; s < samples.length; s++) {
            long startBytes = bean.getThreadAllocatedBytes(thread);
            long startTime = System.nanoTime();
            for (int i = 0; i < repeats; i++) query.run();
            long nanos = (System.nanoTime() - startTime) / repeats;
            long endBytes = bean.getThreadAllocatedBytes(thread);
            samples[s] = new Sample(nanos, startBytes < 0 ? -1L : (endBytes - startBytes) / repeats);
        }
        Arrays.sort(samples, Comparator.comparingLong(Sample::nanos));
        var median = samples[samples.length / 2];
        return Map.of("warmup", (long) warmup, "iterationsPerSample", (long) repeats, "samples", (long) samples.length,
                "nsPerOperation", median.nanos(), "bytesPerOperation", median.bytes());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

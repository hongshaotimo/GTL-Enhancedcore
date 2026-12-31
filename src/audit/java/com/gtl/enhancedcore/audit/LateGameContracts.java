package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.me.cells.BasicCellInventory;
import appeng.me.storage.DriveWatcher;
import appeng.me.storage.NetworkStorage;
import appeng.util.prioritylist.IPartitionList;
import com.gtl.enhancedcore.common.recipe.iv.IvRemainingTime;
import com.lowdragmc.lowdraglib.syncdata.ITagSerializable;
import com.lowdragmc.lowdraglib.syncdata.payload.ArrayPayload;
import com.lowdragmc.lowdraglib.syncdata.payload.ITypedPayload;
import com.lowdragmc.lowdraglib.syncdata.payload.NbtTagPayload;
import com.lowdragmc.lowdraglib.syncdata.payload.StringPayload;
import java.math.BigInteger;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.Items;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntProviderIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvRecipeInputs;
import com.lowdragmc.lowdraglib.misc.FluidTransferList;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.sun.management.ThreadMXBean;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import static com.gtl.enhancedcore.audit.LateGameGrid.require;

/** Differential checks against LDLib's real tanks and the complete ordered GT recipe lists. */
final class LateGameContracts {
    private static volatile int observed;

    /** Reproduce a registration between acquiring and consuming an iterator, without touching live renderers. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> rendererIteration() throws Exception {
        var registry = new java.util.LinkedHashSet<>(List.of("first", "second"));
        var old = registry.iterator();
        synchronized (registry) { registry.add("third"); }
        try {
            old.next();
            throw new AssertionError("Control did not invalidate iterator");
        } catch (java.util.ConcurrentModificationException expected) {
            // LDLib writers use the set monitor, the old readers hold a live HashSet iterator.
        }
        var atlas = Arrays.stream(net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader.class.getDeclaredMethods())
                .filter(m -> m.getName().endsWith("enhancedcore$atlasRenderers")).findFirst();
        boolean models = Arrays.stream(com.lowdragmc.lowdraglib.client.forge.ClientProxyImpl.class.getDeclaredMethods())
                .anyMatch(m -> m.getName().endsWith("enhancedcore$additionalRenderers"));
        if (atlas.isEmpty()) {
            require(!models, "Only one renderer reader was patched");
            return Map.of("liveIteratorFailed", true, "patched", false);
        }
        require(models, "Missing model reader patch");
        var method = atlas.orElseThrow();
        method.setAccessible(true);
        var snapshot = (java.util.Iterator<String>) method.invoke(null, registry);
        synchronized (registry) { registry.add("fourth"); }
        var copy = new ArrayList<String>();
        snapshot.forEachRemaining(copy::add);
        require(copy.equals(List.of("first", "second", "third")), "Registration changed in-flight snapshot");
        copy.clear();
        ((java.util.Iterator<String>) method.invoke(null, registry)).forEachRemaining(copy::add);
        require(copy.equals(List.copyOf(registry)), "Missing renderer in subsequent pass");
        return Map.of("liveIteratorFailed", true, "patched", true, "before", 3, "after", 4);
    }


    @SuppressWarnings("unchecked")
    static Map<String, Object> slotMemory(Object[] slots) {
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        var first = (ITagSerializable<CompoundTag>) slots[0];
        var reference = first.serializeNBT();
        for (Object slot : slots) {
            var tag = ((ITagSerializable<CompoundTag>) slot).serializeNBT();
            require(tag.equals(reference), "Unexpected contents in new slot");
            tag.putLong("isolated", Long.MAX_VALUE);
        }
        require(reference.equals(first.serializeNBT()) && !reference.contains("isolated"), "Slot tags shared");
        long[] bytes = new long[9];
        for (int round = -3; round < bytes.length; round++) {
            int fields = 0;
            long id = Thread.currentThread().threadId();
            long start = bean.getThreadAllocatedBytes(id);
            for (Object slot : slots) fields += ((ITagSerializable<CompoundTag>) slot).serializeNBT().size();
            if (round >= 0) bytes[round] = bean.getThreadAllocatedBytes(id) - start;
            observed = fields;
        }
        Arrays.sort(bytes);
        return Map.of("slots", slots.length, "bytes", bytes[4], "class", reference.getClass().getSimpleName());
    }

    @SuppressWarnings("unchecked")
    static boolean mixedSlot(Object slot) throws Exception {
        var serial = (ITagSerializable<CompoundTag>) slot;
        var saved = serial.serializeNBT();
        require(!saved.isEmpty() && saved.equals(saved.copy()), "Mixed stock missing");
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(saved, new DataOutputStream(bytes));
        var decoded = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        require(decoded.equals(saved), "Slot NBT mismatch");
        serial.deserializeNBT(decoded);
        var reloaded = serial.serializeNBT();
        if (saved.equals(reloaded)) return false;
        require(sameStock(saved, reloaded), "Mixed stock changed after loading " + saved + " -> " + reloaded);
        System.out.println("[LateLoad] stock rows reordered, all fields and quantities equal " + saved.getAllKeys());
        return true;
    }

    // Only the inventory maps are unordered. Keep duplicate counts, full key NBT, exact amounts
    // and every other field, including nested list order and the virtual circuit, unchanged.
    private static boolean sameStock(CompoundTag saved, CompoundTag reloaded) {
        if (!saved.getAllKeys().equals(reloaded.getAllKeys())) return false;
        for (var key : saved.getAllKeys()) {
            Tag expected = saved.get(key), actual = reloaded.get(key);
            if (expected.equals(actual)) continue;
            if (!(expected instanceof ListTag before) || !(actual instanceof ListTag after)
                    || before.size() != after.size() || !List.of("inventory", "fluidInventory", "wideInput").contains(key))
                return false;
            var unmatched = new ArrayList<Tag>(after);
            for (Tag row : before) if (!unmatched.remove(row)) return false;
            if (!unmatched.isEmpty()) return false;
        }
        return true;
    }


    static Map<String, Object> payloads() throws Exception {
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        var stats = new LinkedHashMap<String, Object>();
        for (int size : new int[] {1, 63, 64, 288, 1800}) {
            var contents = new ITypedPayload<?>[size];
            for (int i = 0; i < size; i++) {
                var tag = new CompoundTag();
                tag.putLong("slot", i);
                contents[i] = (i & 1) == 0 ? NbtTagPayload.of(tag) : StringPayload.of("fluid-" + i);
            }
            var data = ArrayPayload.of(contents);
            var saved = (ListTag) data.serializeNBT();
            require(saved.size() == size, "Missing array entry");
            for (int i = 0; i < size; i++) {
                var row = saved.getCompound(i);
                require(row.size() == 2 && row.getByte("t") == contents[i].getType()
                        && row.get("p").equals(contents[i].serializeNBT()), "Array envelope " + i);
            }
            var compound = new CompoundTag();
            compound.put("array", saved);
            var bytes = new ByteArrayOutputStream();
            NbtIo.write(compound, new DataOutputStream(bytes));
            var restored = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
            var decoded = new ArrayPayload();
            decoded.deserializeNBT(restored.get("array"));
            require(saved.equals(decoded.serializeNBT()) && saved.equals(saved.copy()), "Array round trip");
            saved.getCompound(0).putString("third", "independent");
            require((size == 1 || !saved.getCompound(1).contains("third"))
                    && !((ListTag) data.serializeNBT()).getCompound(0).contains("third"), "Shared payload envelope");
            long[] allocation = new long[9];
            for (int i = -3; i < allocation.length; i++) {
                long before = bean.getThreadAllocatedBytes(thread);
                observed = ((ListTag) data.serializeNBT()).size();
                if (i >= 0) allocation[i] = bean.getThreadAllocatedBytes(thread) - before;
            }
            Arrays.sort(allocation);
            stats.put(Integer.toString(size), Map.of("bytes", allocation[4], "nbtSize", bytes.size(),
                    "type", saved.getCompound(0).getClass().getSimpleName()));
        }
        return stats;
    }

    static int estimates() {
        int tested = 0;
        var max = BigInteger.valueOf(Integer.MAX_VALUE);
        for (var amount : List.of(BigInteger.ZERO, BigInteger.ONE, BigInteger.valueOf(2318),
                BigInteger.valueOf(Long.MAX_VALUE), BigInteger.ONE.shiftLeft(63), BigInteger.ONE.shiftLeft(1024))) {
            for (long power : new long[] {1, 2, 63, 2318, Long.MAX_VALUE}) {
                var divisor = BigInteger.valueOf(power);
                for (int elapsed : new int[] {0, 1, 1700, Integer.MAX_VALUE - 1, Integer.MAX_VALUE}) {
                    for (int minimum : new int[] {0, 1, 20, 9999, Integer.MAX_VALUE}) {
                        int expected = amount.add(divisor).subtract(BigInteger.ONE).divide(divisor)
                                .max(BigInteger.valueOf(Math.max(1L, (long) minimum - elapsed)))
                                .add(BigInteger.valueOf(elapsed)).min(max).intValueExact();
                        require(IvRemainingTime.estimatedDuration(amount, power, elapsed, minimum) == expected,
                                "Different IV estimate at " + amount + "/" + power);
                        tested++;
                    }
                }
            }
        }
        return tested;
    }


    private static BasicCellInventory disk(String type) {
        var id = new net.minecraft.resources.ResourceLocation("ae2", type + "_storage_cell_256k");
        var stack = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id).getDefaultInstance();
        return BasicCellInventory.createInventory(stack, () -> {});
    }

    /** Verify the live priority walk, including an opaque drive impersonating a normal item disk. */
    static Map<String, Object> cells(ServerPlayer player) {
        var storage = new NetworkStorage();
        var source = IActionSource.ofPlayer(player);
        var item = AEItemKey.of(Items.GOLD_INGOT);
        var fluid = AEFluidKey.of(Fluids.WATER);
        var itemDrive = new DriveWatcher(disk("item"), () -> {});
        var fluidDrive = new DriveWatcher(disk("fluid"), () -> {});
        storage.mount(200, itemDrive);
        require(storage.insert(fluid, 1000, Actionable.SIMULATE, source) == 0
                && storage.insert(fluid, 1000, Actionable.MODULATE, source) == 0, "Wrong-type drive accepted liquid");
        storage.mount(100, fluidDrive);
        require(storage.insert(fluid, 1000, Actionable.SIMULATE, source) == 1000
                && storage.extract(fluid, 1000, Actionable.SIMULATE, source) == 0, "Probe wrote to disk");
        require(storage.insert(fluid, 1000, Actionable.MODULATE, source) == 1000
                && fluidDrive.extract(fluid, 1000, Actionable.SIMULATE, source) == 1000, "Missed compatible drive");
        storage.unmount(itemDrive);
        require(storage.insert(item, 31, Actionable.MODULATE, source) == 0, "Removed drive still accepted items");
        storage.mount(50, itemDrive);
        require(storage.insert(item, 31, Actionable.MODULATE, source) == 31
                && itemDrive.extract(item, 31, Actionable.SIMULATE, source) == 31, "Remounted drive not reached");
        var custom = new DriveWatcher(disk("item"), () -> {}) {
            long water;
            @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource actor) {
                if (!fluid.equals(key)) return 0;
                long accepted = Math.min(amount, 13L - water);
                if (mode == Actionable.MODULATE) water += accepted;
                return accepted;
            }
        };
        storage.mount(300, custom);
        require(storage.insert(fluid, 17, Actionable.SIMULATE, source) == 17 && custom.water == 0, "Custom simulation");
        require(storage.insert(fluid, 17, Actionable.MODULATE, source) == 17 && custom.water == 13
                && storage.extract(fluid, 2000, Actionable.MODULATE, source) == 1004, "Custom drive skipped or misordered");
        require(storage.extract(item, 99, Actionable.MODULATE, source) == 31, "Item accounting failed");
        storage.unmount(custom);
        storage.unmount(itemDrive);
        storage.unmount(fluidDrive);
        // Prefer an existing key over a previously mounted empty disk at the same priority.
        var empty = new DriveWatcher(disk("item"), () -> {});
        storage.mount(20, empty);
        storage.mount(20, itemDrive);
        require(itemDrive.insert(item, 1, Actionable.MODULATE, source) == 1
                && storage.insert(item, 32, Actionable.SIMULATE, source) == 32
                && itemDrive.extract(item, 99, Actionable.SIMULATE, source) == 1
                && storage.insert(item, 32, Actionable.MODULATE, source) == 32
                && itemDrive.extract(item, 99, Actionable.SIMULATE, source) == 33
                && empty.extract(item, 99, Actionable.SIMULATE, source) == 0, "Existing key preference");
        var filter = IPartitionList.builder();
        filter.add(item);
        empty.setPartitionList(filter.build());
        require(storage.insert(item, 9, Actionable.MODULATE, source) == 9
                && empty.extract(item, 99, Actionable.MODULATE, source) == 9, "Wrapper whitelist priority");
        itemDrive.setAllowInsertion(false);
        storage.unmount(empty);
        require(storage.insert(item, 2, Actionable.MODULATE, source) == 0
                && storage.extract(item, 99, Actionable.MODULATE, source) == 33, "Insertion permission");
        itemDrive.setAllowInsertion(true);
        itemDrive.setVoidOverflow(true);
        require(storage.insert(fluid, 8, Actionable.SIMULATE, source) == 8
                && storage.insert(fluid, 8, Actionable.MODULATE, source) == 8
                && storage.extract(fluid, 8, Actionable.SIMULATE, source) == 0, "Wrapper void policy");
        storage.unmount(itemDrive);
        return Map.of("customWater", custom.water, "storedWater", 1004, "items", 31, "remounted", true,
                "samePriority", 33, "whitelist", 9, "voided", 8, "deniedInsert", true);
    }


    static Map<String, Object> tanks(MEPatternBufferPartMachine machine) throws Exception {
        var field = MEPatternBufferPartMachine.class.getDeclaredField("catalystFluids");
        field.setAccessible(true);
        var installed = (FluidTransferList[]) field.get(machine);
        var first = installed[0];
        require(first.getTanks() == 9, "nine catalyst tanks");
        var vanilla = new FluidTransferList(first.transfers);
        var baseline = vanilla.serializeNBT();
        for (var slot : installed) {
            require(slot.getClass() == first.getClass() && slot.serializeNBT().equals(baseline), "empty tank mismatch");
        }
        var firstTag = first.serializeNBT();
        firstTag.getList("tanks", Tag.TAG_COMPOUND).getCompound(0).putLong("Amount", 99);
        require(firstTag.getList("tanks", Tag.TAG_COMPOUND).getCompound(1).getLong("Amount") == 0
                && first.serializeNBT().equals(baseline) && installed[1].serializeNBT().equals(baseline), "shared mutable NBT");
        var marker = new CompoundTag();
        marker.putString("source", "late-load");
        first.setFluidInTank(8, FluidStack.create(Fluids.WATER, 1903, marker));
        first.setFluidInTank(1, FluidStack.create(Fluids.LAVA, 27));
        var actual = first.serializeNBT();
        require(actual.equals(vanilla.serializeNBT()) && actual.equals(actual.copy()), "mixed fluid NBT differs");
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(actual, new DataOutputStream(bytes));
        var copy = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        first.deserializeNBT(baseline);
        require(first.serializeNBT().equals(baseline), "restore empty tanks");
        first.deserializeNBT(copy);
        require(actual.equals(first.serializeNBT()) && first.getFluidInTank(8).getAmount() == 1903
                && marker.equals(first.getFluidInTank(8).getTag()), "tagged fluid restore");
        first.deserializeNBT(baseline);
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        var time = new long[7];
        var memory = new long[7];
        for (int round = -3; round < 7; round++) {
            long allocated = bean.getThreadAllocatedBytes(thread), start = System.nanoTime();
            int count = 0;
            for (var slot : installed) count += slot.serializeNBT().getList("tanks", Tag.TAG_COMPOUND).size();
            if (round >= 0) {
                time[round] = System.nanoTime() - start;
                memory[round] = bean.getThreadAllocatedBytes(thread) - allocated;
            }
            observed = count;
            require(observed == installed.length * 9, "tank count");
        }
        Arrays.sort(time);
        Arrays.sort(memory);
        return Map.of("class", first.getClass().getName(), "slots", installed.length, "tanks", observed,
                "emptyBytesPerSave", memory[3], "emptyNsPerSave", time[3], "roundTrip", true);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> recipes(ServerPlayer player) throws Exception {
        Method candidates;
        try {
            candidates = Class.forName("com.gtl.enhancedcore.common.recipe.iv.IvDispatchRecipes")
                    .getMethod("candidates", Level.class, GTRecipeType.class, Map.class);
        } catch (ClassNotFoundException absentInBaseline) { candidates = null; }
        var summary = new LinkedHashMap<String, Object>();
        summary.put("index", candidates != null);
        for (var type : List.of(GTRecipeTypes.FORGE_HAMMER_RECIPES, GTRecipeTypes.FURNACE_RECIPES,
                GTRecipeTypes.CENTRIFUGE_RECIPES, GTRecipeTypes.MIXER_RECIPES, GTRecipeTypes.CHEMICAL_BATH_RECIPES)) {
            var all = IvBuffers.recipes(player.serverLevel(), type);
            var order = new IdentityHashMap<GTRecipe, Integer>();
            var expected = new LinkedHashMap<AEKey, List<GTRecipe>>();
            int ordinal = 0;
            for (var recipe : all) {
                order.put(recipe, ordinal++);
                if (recipe.outputs.keySet().stream().anyMatch(c -> c != ItemRecipeCapability.CAP && c != FluidRecipeCapability.CAP)
                        || recipe.outputs.values().stream().flatMap(List::stream).anyMatch(c -> c.content instanceof IntProviderIngredient)) continue;
                for (var key : IvRecipeInputs.outputs(recipe.outputs).keySet())
                    expected.computeIfAbsent(key, unused -> new ArrayList<>()).add(recipe);
            }
            long rows = 0, required = 0;
            for (var e : expected.entrySet()) {
                if (candidates == null) { rows += all.size(); required += e.getValue().size(); continue; }
                var list = (List<GTRecipe>) candidates.invoke(null, player.serverLevel(), type, Map.of(e.getKey(), 1L));
                int last = -1, cursor = 0;
                for (var recipe : list) {
                    int pos = order.get(recipe);
                    require(pos > last, "duplicate or reordered IV candidate");
                    if (cursor < e.getValue().size() && e.getValue().get(cursor) == recipe) cursor++;
                    last = pos;
                }
                require(cursor == e.getValue().size(), "lost candidate for " + e.getKey());
                rows += list.size();
                required += cursor;
            }
            summary.put(type.registryName.toString(), Map.of("recipes", all.size(), "keys", expected.size(),
                    "requiredPairs", required, "candidatePairs", rows));
        }
        if (candidates != null) {
            var clear = candidates.getDeclaringClass().getDeclaredMethod("clear");
            clear.setAccessible(true);
            clear.invoke(null);
            summary.put("clearedBeforeFactory", true);
        }
        return summary;
    }
}

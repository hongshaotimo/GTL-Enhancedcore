package com.gtl.enhancedcore.common.performance;

import it.unimi.dsi.fastutil.objects.Object2LongFunction;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.TypeInsnNode;

/** These tables are used for matching and NBT. Equal contents alone do not preserve extraction order. */
public final class PatternSlotStorageRegression {
    private PatternSlotStorageRegression() {}

    private record Key(int index) implements java.io.Serializable {
        @Override public int hashCode() { return index & 15; }
    }

    public static int run() throws Exception {
        checkSlotConstructors();
        reserveBeforeWrite();
        serializedTables(false);
        serializedTables(true);
        int checks = 4;
        for (int method = 0; method < 10; method++) {
            var map = new Object2LongOpenHashMap<Key>();
            var set = new ObjectOpenHashSet<Key>();
            var amounts = PatternSlotStorage.<Key>amounts();
            var supplies = PatternSlotStorage.<Key>supplies();
            var originalKeys = amounts.keySet();
            amounts.defaultReturnValue(-7);
            map.defaultReturnValue(-7);
            amounts.putAll(Map.of());
            supplies.addAll(List.of());
            if (amounts.getLong(null) != -7 || !originalKeys.isEmpty() || supplies.contains(null)
                    || capacity(amounts) >= capacity(map) || capacity(supplies) >= capacity(set))
                throw new AssertionError("Reading an unused slot should not expand it");
            first(map, set, method);
            first(amounts, supplies, method);
            equal(map, amounts, set, supplies);
            if (!originalKeys.equals(amounts.keySet()))
                throw new AssertionError("An existing view must remain live after the first write");
            checks += 3;

            for (int i = 0; i < 144; i++) {
                Key key = i == 137 ? null : new Key(i);
                long value = Long.MAX_VALUE - i;
                if (amounts.addTo(key, value) != map.addTo(key, value) || supplies.add(key) != set.add(key))
                    throw new AssertionError("Mutation result changed at " + i);
                equal(map, amounts, set, supplies);
                checks++;
            }
            for (int i = 0; i < 144; i++) {
                Key key = i == 137 ? null : new Key(i);
                if (amounts.removeLong(key) != map.removeLong(key) || supplies.remove(key) != set.remove(key))
                    throw new AssertionError("Removal changed at " + i);
                equal(map, amounts, set, supplies);
                checks++;
            }
            map.clear(); amounts.clear(); set.clear(); supplies.clear();
            if (amounts.trim() != map.trim() || supplies.trim() != set.trim())
                throw new AssertionError("Trim failed");
            first(map, set, method);
            first(amounts, supplies, method);
            equal(map, amounts, set, supplies);
            checks++;
        }
        return checks;
    }

    private static void reserveBeforeWrite() throws Exception {
        var map = new Object2LongOpenHashMap<Key>();
        var set = new ObjectOpenHashSet<Key>();
        var amounts = PatternSlotStorage.<Key>amounts();
        var supplies = PatternSlotStorage.<Key>supplies();
        // Private in 8.5.9. Exercise a pre-grown table even if a dependency exposes it later.
        for (var table : List.of(map, amounts, set, supplies)) {
            var type = table instanceof ObjectOpenHashSet<?> ? ObjectOpenHashSet.class : Object2LongOpenHashMap.class;
            var reserve = type.getDeclaredMethod("ensureCapacity", int.class);
            reserve.setAccessible(true);
            reserve.invoke(table, 512);
        }
        first(map, set, 1);
        first(amounts, supplies, 1);
        if (capacity(amounts) < 512 || capacity(supplies) < 512) throw new AssertionError("Lost reservation");
        equal(map, amounts, set, supplies);
    }

    private static void serializedTables(boolean populated) throws Exception {
        var map = new Object2LongOpenHashMap<Key>();
        var set = new ObjectOpenHashSet<Key>();
        var amounts = PatternSlotStorage.<Key>amounts();
        var supplies = PatternSlotStorage.<Key>supplies();
        if (populated) {
            first(map, set, 1);
            first(amounts, supplies, 1);
        }
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) {
            out.writeObject(map);
            out.writeObject(set);
            out.writeObject(amounts);
            out.writeObject(supplies);
        }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restoreAndWrite(in);
        }
    }

    @SuppressWarnings("unchecked")
    private static void restoreAndWrite(ObjectInputStream in) throws Exception {
        var map = (Object2LongOpenHashMap<Key>) in.readObject();
        var set = (ObjectOpenHashSet<Key>) in.readObject();
        var amounts = (Object2LongOpenHashMap<Key>) in.readObject();
        var supplies = (ObjectOpenHashSet<Key>) in.readObject();
        equal(map, amounts, set, supplies);
        first(map, set, 8);
        first(amounts, supplies, 8);
        equal(map, amounts, set, supplies);
    }

    private static void first(Object2LongOpenHashMap<Key> map, ObjectOpenHashSet<Key> set, int method) {
        var k = new Key(420);
        switch (method) {
            case 0 -> map.put(k, 5L);
            case 1 -> map.addTo(k, 1L);
            case 2 -> map.putIfAbsent(k, 3L);
            case 3 -> map.putAll(Map.of(k, 12L));
            case 4 -> map.computeIfAbsent(k, (ToLongFunction<Key>) key -> 2L);
            case 5 -> map.computeIfAbsent(k, (Object2LongFunction<Key>) key -> 4L);
            case 6 -> map.computeLong(k, (key, value) -> 7L);
            case 7 -> map.merge(k, 2L, Long::sum);
            case 8 -> map.put(null, 11L);
            case 9 -> ((Map<Key, Long>) map).put(k, 8L);
            default -> throw new AssertionError();
        }
        switch (method % 4) {
            case 0 -> set.add(k);
            case 1 -> set.addOrGet(k);
            case 2 -> set.addAll(List.of(k, new Key(436)));
            case 3 -> set.add(null);
        }
    }

    private static int capacity(Object table) throws ReflectiveOperationException {
        var type = table instanceof ObjectOpenHashSet<?> ? ObjectOpenHashSet.class : Object2LongOpenHashMap.class;
        var field = type.getDeclaredField("n");
        field.setAccessible(true);
        return field.getInt(table);
    }

    private static void equal(Object2LongOpenHashMap<Key> reference, Object2LongOpenHashMap<Key> actual,
                              ObjectOpenHashSet<Key> set, ObjectOpenHashSet<Key> actualSet) throws Exception {
        if (!reference.equals(actual) || !Arrays.equals(reference.keySet().toArray(), actual.keySet().toArray())
                || !Arrays.equals(set.toArray(), actualSet.toArray()) || capacity(reference) != capacity(actual)
                || capacity(set) != capacity(actualSet))
            throw new AssertionError("Changed slot ordering, capacity or amounts at size " + actual.size());
    }

    private static void checkSlotConstructors() throws IOException {
        String name = "/org/gtlcore/gtlcore/common/machine/multiblock/part/ae/MEPatternBufferPartMachineBase$InternalSlot.class";
        var node = new ClassNode();
        try (var input = PatternSlotStorageRegression.class.getResourceAsStream(name)) {
            new ClassReader(input).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        int maps = 0, sets = 0;
        for (var method : node.methods) if (method.name.equals("<init>")) for (var insn : method.instructions) {
            if (!(insn instanceof TypeInsnNode type) || type.getOpcode() != Opcodes.NEW) continue;
            if (type.desc.equals("it/unimi/dsi/fastutil/objects/Object2LongOpenHashMap")) maps++;
            if (type.desc.equals("it/unimi/dsi/fastutil/objects/ObjectOpenHashSet")) sets++;
        }
        if (maps != 2 || sets != 4) throw new AssertionError("Recheck GTLCore pattern slot allocation hooks");
    }
}

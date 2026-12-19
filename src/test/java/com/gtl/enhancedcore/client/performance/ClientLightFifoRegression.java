package com.gtl.enhancedcore.client.performance;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.NoSuchElementException;
import java.util.SplittableRandom;
import java.util.function.LongSupplier;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

/** Inspect the mapped classpath without launching Minecraft, then compare against the frozen FastUtil. */
public final class ClientLightFifoRegression {
    private static long checked;

    public static void main(String[] args) throws ReflectiveOperationException, IOException {
        System.out.println("Client light queue checks: " + run());
    }

    public static int run() throws ReflectiveOperationException, IOException {
        checked = 0;
        bindingContract();
        fallbackAndEmpty();
        wrappedPairs();
        exceptionalWave();
        lease();
        repeatedBrightWaves();
        differential();
        return Math.toIntExact(checked);
    }

    // Verify the compiled selectors, not source strings or the mere presence of the Owner interface.
    // The real post-transform pair of writes and the 40-tick lease still require the Forge probe.
    private static void bindingContract() throws IOException {
        String engine = "net/minecraft/world/level/lighting/LightEngine";
        String ctor = "(Lnet/minecraft/world/level/chunk/LightChunkGetter;Lnet/minecraft/world/level/lighting/LayerLightSectionStorage;)V";
        String fifo = "it/unimi/dsi/fastutil/longs/LongArrayFIFOQueue";
        String type = "L" + fifo + ";";
        var mixin = bytecode("com/gtl/enhancedcore/mixin/performance/client/ClientLightFifoMixin");
        var hooks = mixin.methods.stream().filter(m -> m.name.equals("enhancedcore$retainClientFifo")).toList();
        check(hooks.size() == 1, "one shared FIFO value handler");
        var hook = hooks.get(0);
        check((hook.access & Opcodes.ACC_STATIC) == 0
                && hook.desc.equals("(" + type + "Lnet/minecraft/world/level/chunk/LightChunkGetter;)" + type),
                "capture the actual owner argument on the engine under construction");
        var annotation = java.util.stream.Stream.of(hook.visibleAnnotations, hook.invisibleAnnotations)
                .filter(java.util.Objects::nonNull).flatMap(java.util.Collection::stream)
                .filter(a -> a.desc.equals("Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;"))
                .findFirst().orElseThrow();
        check(java.util.List.of("<init>" + ctor).equals(value(annotation, "method"))
                && value(annotation, "slice") == null && Integer.valueOf(0).equals(value(annotation, "require"))
                && Integer.valueOf(2).equals(value(annotation, "expect"))
                && Integer.valueOf(2).equals(value(annotation, "allow")), "no unmapped FIELD slices; optional in other packs");
        var points = (java.util.List<?>) value(annotation, "at");
        check(points.size() == 2, "both queue allocations selected");
        for (int i = 0; i < points.size(); i++) {
            var point = (AnnotationNode) points.get(i);
            check("NEW".equals(value(point, "value")) && ("()" + type).equals(value(point, "target"))
                    && Integer.valueOf(i).equals(value(point, "ordinal")) && Boolean.FALSE.equals(value(point, "remap")),
                    "mapped-name-independent FIFO ordinal " + i);
        }

        var target = bytecode(engine);
        var slots = new java.util.HashSet<String>();
        for (var field : target.fields) {
            if (field.desc.equals(type) && (field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL))
                    == (Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL)) slots.add(field.name);
        }
        check(slots.size() == 2, "two private final vanilla FIFO slots");
        var init = target.methods.stream().filter(m -> m.name.equals("<init>") && m.desc.equals(ctor)).findFirst().orElseThrow();
        int allocations = 0;
        for (var node : init.instructions) {
            if (!(node instanceof TypeInsnNode allocation) || node.getOpcode() != Opcodes.NEW || !fifo.equals(allocation.desc)) continue;
            allocations++;
            var dup = node.getNext();
            check(dup != null && dup.getOpcode() == Opcodes.DUP
                    && dup.getNext() instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESPECIAL
                    && fifo.equals(call.owner) && "<init>".equals(call.name) && "()V".equals(call.desc)
                    && call.getNext() instanceof FieldInsnNode write && write.getOpcode() == Opcodes.PUTFIELD
                    && engine.equals(write.owner) && type.equals(write.desc) && slots.remove(write.name),
                    "unambiguous direct no-arg allocation into a distinct vanilla slot");
        }
        check(allocations == 2 && slots.isEmpty(), "no stray or missing vanilla FIFO allocations");
    }

    private static Object value(AnnotationNode node, String key) {
        for (int i = 0; i < node.values.size(); i += 2) {
            if (key.equals(node.values.get(i))) return node.values.get(i + 1);
        }
        return null;
    }

    private static ClassNode bytecode(String name) throws IOException {
        var node = new ClassNode();
        try (var in = ClientLightFifoRegression.class.getResourceAsStream("/" + name + ".class")) {
            if (in == null) throw new AssertionError("Missing class resource: " + name);
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return node;
    }

    private static void check(boolean condition, String label) {
        checked++;
        if (!condition) throw new AssertionError(label);
    }

    private static void empty(LongSupplier action) {
        try {
            action.getAsLong();
        } catch (NoSuchElementException expected) {
            check(true, "native empty exception");
            return;
        }
        throw new AssertionError("Expected an empty queue exception");
    }

    private static void fallbackAndEmpty() {
        check(ClientLightFifo.replaceExact(null) == null, "missing queue untouched");
        check(ClientLightFifo.replaceExact(new LongArrayFIFOQueue() {}) == null, "custom FIFO untouched");
        var busy = new LongArrayFIFOQueue();
        busy.enqueue(0x897654321abcdefL);
        check(ClientLightFifo.replaceExact(busy) == null && busy.firstLong() == 0x897654321abcdefL,
                "populated FIFO untouched");
        var pair = new Pair();
        check(pair.changed.capacity() == ClientLightFifo.SEED, "odd seed");
        empty(pair.original::dequeueLong);
        empty(pair.changed::dequeueLong);
        empty(pair.original::firstLong);
        empty(pair.changed::firstLong);
        empty(pair.original::lastLong);
        empty(pair.changed::lastLong);
    }

    private static void wrappedPairs() {
        var q = new Pair();
        for (int i = 0; i < 200; i++) q.enqueuePair(i);
        for (int i = 0; i < 120; i++) q.dequeuePair();
        for (int i = 200; i < 340; i++) q.enqueuePair(i);
        check(q.changed.capacity() == ClientLightFifo.SEED, "wrapped pair wave stayed at seed");
        while (!q.changed.isEmpty()) q.dequeuePair();
        check(q.original.isEmpty(), "original paired drain");
        empty(q.changed::dequeueLong);
    }

    private static void exceptionalWave() {
        var q = new Pair();
        // One extra pair grows exactly past the permitted retention ceiling.
        int pairs = ClientLightFifo.RETAIN / 2;
        for (int i = 0; i < pairs; i++) q.enqueuePair(i);
        check(q.changed.capacity() == 2 * ClientLightFifo.RETAIN, "allowed grow above retention cap");
        for (int i = 0; i < pairs; i++) q.dequeuePair();
        check(q.changed.capacity() == ClientLightFifo.RETAIN, "oversized FIFO used vanilla shrink");
        check(q.original.isEmpty() && q.changed.isEmpty(), "oversized wave fully processed");
    }

    private static void lease() {
        var q = new Pair();
        for (int i = 0; i < 800; i++) q.enqueuePair(i);
        int high = q.changed.capacity();
        check(high > ClientLightFifo.SEED, "lease acquired on actual growth");
        while (!q.changed.isEmpty()) q.dequeuePair();
        q.changed.finishTick(); // The tick that performed work isn't idle.
        for (int i = 1; i < ClientLightFifo.IDLE_TICKS; i++) q.changed.finishTick();
        check(q.changed.capacity() == high, "not reclaimed prematurely");
        q.enqueue(Long.MIN_VALUE);
        for (int i = 0; i < ClientLightFifo.IDLE_TICKS + 1; i++) q.changed.finishTick();
        check(q.changed.capacity() == high && q.changed.size() == 1, "nonempty queue never reclaimed");
        q.dequeue();
        q.changed.finishTick();
        for (int i = 1; i < ClientLightFifo.IDLE_TICKS; i++) {
            q.changed.finishTick();
            check(q.changed.capacity() == high, "stable grace period");
        }
        q.changed.finishTick();
        check(q.changed.capacity() == ClientLightFifo.SEED, "idle release returns to odd seed");
        check(q.changed.isEmpty() && q.original.isEmpty(), "empty after fallback");
        for (int i = 0; i < 500; i++) q.enqueuePair(i);
        check(q.changed.capacity() == 2 * ClientLightFifo.SEED, "regrows from the same seed");
        while (!q.changed.isEmpty()) q.dequeuePair();
    }

    private static void repeatedBrightWaves() throws ReflectiveOperationException {
        var q = new Pair();
        Field backing = LongArrayFIFOQueue.class.getDeclaredField("array");
        backing.setAccessible(true);
        for (int i = 0; i < 55_000; i++) q.enqueuePair(i);
        int high = q.changed.capacity();
        Object retained = backing.get(q.changed);
        while (!q.changed.isEmpty()) q.dequeuePair();
        check(high == (ClientLightFifo.SEED << 8), "half-region aligned 130816 array length");
        for (int wave = 0; wave < 28; wave++) {
            for (int i = 0; i < 55_000; i++) q.enqueuePair(i);
            while (!q.changed.isEmpty()) q.dequeuePair();
            q.changed.finishTick();
            check(q.changed.capacity() == high && backing.get(q.changed) == retained,
                    "same backing array across all incoming waves");
        }
    }

    private static void differential() {
        var rng = new SplittableRandom(0x28f1f04);
        for (int seed = 0; seed < 12; seed++) {
            var q = new Pair();
            for (int i = 0; i < 22_000; i++) {
                switch (rng.nextInt(12)) {
                    case 0, 1, 2, 3, 4, 5 -> q.enqueue(rng.nextLong());
                    case 6, 7, 8, 9 -> {
                        if (q.changed.isEmpty()) empty(q.changed::dequeueLong);
                        else q.dequeue();
                    }
                    case 10 -> {
                        q.changed.finishTick();
                        check(q.changed.size() == q.original.size(), "lease is invisible to FIFO");
                    }
                    case 11 -> {
                        if (!q.changed.isEmpty()) {
                            check(q.changed.firstLong() == q.original.firstLong(), "first exact");
                            check(q.changed.lastLong() == q.original.lastLong(), "last exact");
                        }
                    }
                    default -> throw new AssertionError("random case range");
                }
                check(q.original.isEmpty() == q.changed.isEmpty(), "empty agrees");
                check(q.original.size() == q.changed.size(), "size agrees");
            }
            while (!q.changed.isEmpty()) q.dequeue();
        }
    }

    private static final class Pair {
        final LongArrayFIFOQueue original = new LongArrayFIFOQueue();
        final ClientLightFifo changed = ClientLightFifo.replaceExact(new LongArrayFIFOQueue());

        void enqueue(long value) {
            original.enqueue(value);
            changed.enqueue(value);
        }

        void enqueuePair(int index) {
            enqueue(0x64392d33f3f0121fL + index * 5L);
            enqueue(0xfed0abaeaf47L ^ index * 65537L);
        }

        void dequeue() {
            check(original.dequeueLong() == changed.dequeueLong(), "front element exact");
        }

        void dequeuePair() {
            dequeue(); // Packed position.
            dequeue(); // Packed flags, source and direction bits.
        }
    }
}

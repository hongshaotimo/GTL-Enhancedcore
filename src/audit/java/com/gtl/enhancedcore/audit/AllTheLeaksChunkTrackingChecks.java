package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.common.integration.AllTheLeaksChunkTracking;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;

import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Standalone: pass the actual AllTheLeaks 1.1.5 JAR path, not on the runtime classpath. */
public final class AllTheLeaksChunkTrackingChecks {
    private static final String TARGET = "dev.uncandango.alltheleaks.mixin.Trackable";

    public static void main(String[] args) throws Exception {
        try (var jar = new URLClassLoader(new URL[]{Path.of(args[0]).toUri().toURL()}) {
            @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
                if (!TARGET.equals(name)) return super.findClass(name);
                try (var input = getResourceAsStream(name.replace('.', '/') + ".class")) {
                    var node = new ClassNode();
                    new ClassReader(input).accept(node, 0);
                    AllTheLeaksChunkTracking.bind(node, AllTheLeaksChunkTracking.MIXIN);
                    var writer = new ClassWriter(0);
                    node.accept(writer);
                    byte[] bytes = writer.toByteArray();
                    return defineClass(name, bytes, 0, bytes.length);
                } catch (java.io.IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
        }) {
            var target = jar.loadClass(TARGET);
            var factory = target.getDeclaredMethod("lambda$startTracking$0", Class.class);
            factory.setAccessible(true);
            check(factory.invoke(null, Object.class).getClass().getName().equals(TARGET + "$2"),
                    "unrelated category must still use the upstream constructor");
            @SuppressWarnings("unchecked")
            var set = (ObjectOpenCustomHashSet<WeakReference<Object>>) factory.invoke(null, ChunkAccess.class);
            var keep = new String("equal value");
            var other = new String("equal value");
            check(set.add(new WeakReference<>(keep)) && !set.add(new WeakReference<>(keep))
                    && set.add(new WeakReference<>(other)), "deduplicate by live identity, not value");
            List<Object> live = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                live.add(new Object());
                set.add(new WeakReference<>(live.getLast()));
            }
            for (var ref : set) {
                if (ref.refersTo(keep)) continue;
                int hash = set.strategy().hashCode(ref);
                ref.clear();
                check(set.strategy().hashCode(ref) == hash, "clearing must not change a stored reference hash");
            }
            // Add past the 512-slot table's load threshold while cleared refs remain.
            for (int i = 0; i < 400; i++) {
                live.add(new Object());
                set.add(new WeakReference<>(live.getLast()));
            }
            check(set.size() == 602 && !set.add(new WeakReference<>(keep)), "resize retains entries and live deduplication");
            for (var ref : set) {
                if (ref.refersTo(keep)) continue;
                int hash = set.strategy().hashCode(ref);
                ref.clear();
                check(set.strategy().hashCode(ref) == hash, "clearing must not change a stored reference hash");
            }
            target.getMethod("clearNullReferences");
            var buckets = (java.util.Map<?, ?>) target.getField("TRACKABLE_MAP").get(null);
            @SuppressWarnings("unchecked")
            var writable = (java.util.Map<Class<?>, Object>) buckets;
            writable.put(ChunkAccess.class, set);
            target.getMethod("clearNullReferences").invoke(null);
            check(set.size() == 1 && set.iterator().next().refersTo(keep), "upstream cleanup drops cleared entries only");
            Reference.reachabilityFence(live);
            Reference.reachabilityFence(other);
            Reference.reachabilityFence(keep);
        }
        System.out.println("AllTheLeaks 1.1.5 chunk tracking: PASS");
    }

    private static void check(boolean result, String reason) {
        if (!result) throw new AssertionError(reason);
    }
}

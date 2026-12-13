package com.gtl.enhancedcore.common.integration;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.ref.WeakReference;

public final class AllTheLeaksChunkTracking {
    public static final String MIXIN = "com.gtl.enhancedcore.mixin.alltheleaks.ChunkUnloadTrackingMixin";
    private static final String TRACKABLE = "dev/uncandango/alltheleaks/mixin/Trackable";
    private static final String SET = "Lit/unimi/dsi/fastutil/objects/ObjectOpenCustomHashSet;";

    private AllTheLeaksChunkTracking() {}

    public static void bind(ClassNode target, String mixin) {
        if (!MIXIN.equals(mixin)) return;
        MethodInsnNode factory = null;
        for (var method : target.methods) {
            if (!TRACKABLE.equals(target.name) || !method.name.equals("lambda$startTracking$0")
                    || !method.desc.equals("(Ljava/lang/Class;)" + SET)
                    || (method.access & Opcodes.ACC_STATIC) == 0) continue;
            for (var instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESTATIC
                        || !call.itf || !call.owner.equals(TRACKABLE) || !call.name.equals("createWeakRefBasedSet")
                        || !call.desc.equals("()" + SET)) continue;
                if (factory != null) throw unexpectedFactory();
                factory = call;
            }
            if (factory == null) throw unexpectedFactory();
            // Only executed on a computeIfAbsent miss. Keep the original factory for other buckets.
            var type = new VarInsnNode(Opcodes.ALOAD, 0);
            method.instructions.insert(factory, type);
            method.instructions.insert(type, new MethodInsnNode(Opcodes.INVOKESTATIC,
                    "com/gtl/enhancedcore/common/integration/AllTheLeaksChunkTracking", "selectSet",
                    "(" + SET + "Ljava/lang/Class;)" + SET, false));
            method.maxStack = Math.max(method.maxStack, 2);
            return;
        }
        throw unexpectedFactory();
    }

    private static IllegalStateException unexpectedFactory() {
        return new IllegalStateException("AllTheLeaks Trackable bucket factory differs from 1.1.5");
    }

    public static <T> ObjectOpenCustomHashSet<WeakReference<T>> selectSet(
            ObjectOpenCustomHashSet<WeakReference<T>> original, Class<?> baseClass) {
        return baseClass == ChunkAccess.class ? new ChunkSet<>() : original;
    }

    private static final class ChunkSet<T> extends ObjectOpenCustomHashSet<WeakReference<T>> {
        private ChunkSet() {
            super(new Hash.Strategy<>() {
                @Override public int hashCode(WeakReference<T> ref) {
                    if (ref == null) return 0;
                    return ref instanceof StableRef<?> stable ? stable.hash : System.identityHashCode(ref.get());
                }

                @Override public boolean equals(WeakReference<T> first, WeakReference<T> second) {
                    if (first == second) return true;
                    if (first == null || second == null) return false;
                    T live = first.get();
                    return live != null && second.refersTo(live);
                }
            });
        }

        @Override public boolean add(WeakReference<T> reference) {
            return super.add(new StableRef<>(reference.get()));
        }

        @Override public boolean trim() {
            removeIf(ref -> ref.refersTo(null));
            return super.trim();
        }
    }

    private static final class StableRef<T> extends WeakReference<T> {
        private final int hash;

        private StableRef(T referent) {
            super(referent);
            hash = System.identityHashCode(referent != null ? referent : this);
        }
    }
}

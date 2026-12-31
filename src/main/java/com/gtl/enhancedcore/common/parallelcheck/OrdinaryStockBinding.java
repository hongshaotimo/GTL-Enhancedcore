package com.gtl.enhancedcore.common.parallelcheck;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Mixin 0.8.5 cannot inject a static handler into an interface. Observe only the GTL calculator's
 * existing accepted bucket, after its long read and before its iterator advances. If that exact
 * structure changes, the ordinary summary still has the final multiplier, without item evidence.
 * This class loads with the Mixin plugin and must have no game-class dependencies.
 */
public final class OrdinaryStockBinding {
    private OrdinaryStockBinding() {}
    private static final String MAP = "it/unimi/dsi/fastutil/objects/Object2LongMap";
    private static final String ENTRY = MAP + "$Entry";
    private static final String DESC = "(JL" + MAP + ";L" + MAP + ";)J";
    private static final String OBSERVER = "com/gtl/enhancedcore/common/parallelcheck/OrdinaryParallel";

    private static AbstractInsnNode next(AbstractInsnNode current) {
        var n = current.getNext();
        while (n != null && n.getOpcode() < 0) n = n.getNext();
        return n;
    }

    public static void bind(ClassNode target) {
        if (!"org/gtlcore/gtlcore/api/recipe/IParallelLogic".equals(target.name)) return;
        for (var method : target.methods) {
            if (!"calculate".equals(method.name) || !DESC.equals(method.desc) || (method.access & Opcodes.ACC_STATIC) == 0)
                continue;
            VarInsnNode per = null, available = null, entry = null;
            for (var code : method.instructions) {
                if (!(code instanceof MethodInsnNode read)) continue;
                if (OBSERVER.equals(read.owner)) return;
                if (!ENTRY.equals(read.owner) || !"getLongValue".equals(read.name) || !"()J".equals(read.desc)) continue;
                if (!(read.getPrevious() instanceof VarInsnNode load) || load.getOpcode() != Opcodes.ALOAD
                        || !(read.getNext() instanceof VarInsnNode store) || store.getOpcode() != Opcodes.LSTORE) return;
                if (per == null) per = store;
                else if (available == null) { available = store; entry = load; }
                else return;
            }
            if (available == null || per.var != 7 || available.var != 9 || entry.var != 12
                    || !(next(available) instanceof VarInsnNode iterator) || iterator.getOpcode() != Opcodes.ALOAD
                    || !(next(iterator) instanceof MethodInsnNode remove) || !"remove".equals(remove.name)
                    || !"()V".equals(remove.desc) || !"it/unimi/dsi/fastutil/objects/ObjectIterator".equals(remove.owner)) return;
            var copy = new InsnList();
            copy.add(new VarInsnNode(Opcodes.ALOAD, 2));
            copy.add(new VarInsnNode(Opcodes.LLOAD, per.var));
            copy.add(new VarInsnNode(Opcodes.LLOAD, available.var));
            copy.add(new VarInsnNode(Opcodes.ALOAD, entry.var));
            copy.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OBSERVER, "stock", "(L" + MAP + ";JJL" + ENTRY + ";)V", false));
            method.instructions.insert(available, copy);
            method.maxStack = Math.max(method.maxStack, 6);
            return;
        }
    }
}

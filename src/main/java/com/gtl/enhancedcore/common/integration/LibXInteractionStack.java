package com.gtl.enhancedcore.common.integration;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Fix the intermediate maxStack before Mixin 0.8.5 analyses QuestsAdditions' two captures. */
public final class LibXInteractionStack {
    public static final String MARKER = "com.gtl.enhancedcore.mixin.mc.LibXInteractionStackMixin";
    private static final String RESULT = "net/minecraft/world/InteractionResult";
    private static final String USE_ITEM_ON =
            "(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;"
            + "Lnet/minecraft/world/phys/BlockHitResult;)L" + RESULT + ";";

    private LibXInteractionStack() {}

    public static void preApply(ClassNode target) {
        if (!"net/minecraft/server/level/ServerPlayerGameMode".equals(target.name)) return;
        for (var method : target.methods) {
            if (method.maxStack == 5 && method.maxLocals == 15 && method.access == Opcodes.ACC_PUBLIC
                    && "m_7179_".equals(method.name) && USE_ITEM_ON.equals(method.desc) && hasLibXTail(method)) {
                // LibX 5.0.14 keeps PASS on the stack while loading five reference arguments.
                method.maxStack = 6;
                return;
            }
        }
    }

    private static boolean hasLibXTail(MethodNode method) {
        var code = method.instructions.toArray();
        int end = code.length - 1;
        while (end >= 0 && code[end].getOpcode() < 0) end--;
        // PASS; ALOAD 1..5; CoreInteract.useItemOn; DUP; IFNULL L; ARETURN; L; POP; ARETURN.
        int start = end - 12;
        if (start < 0 || !(code[start] instanceof FieldInsnNode pass) || pass.getOpcode() != Opcodes.GETSTATIC
                || !RESULT.equals(pass.owner) || !"PASS".equals(pass.name) || !("L" + RESULT + ";").equals(pass.desc))
            return false;
        for (int i = 1; i <= 5; i++) {
            if (!(code[start + i] instanceof VarInsnNode load) || load.getOpcode() != Opcodes.ALOAD || load.var != i)
                return false;
        }
        return code[start + 6] instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESTATIC && !call.itf
                && "org/moddingx/libx/impl/libxcore/CoreInteract".equals(call.owner)
                && "useItemOn".equals(call.name) && USE_ITEM_ON.equals(call.desc)
                && code[start + 7].getOpcode() == Opcodes.DUP
                && code[start + 8] instanceof JumpInsnNode branch && branch.getOpcode() == Opcodes.IFNULL
                && branch.label == code[start + 10] && code[start + 9].getOpcode() == Opcodes.ARETURN
                && code[start + 11].getOpcode() == Opcodes.POP && code[end].getOpcode() == Opcodes.ARETURN;
    }
}

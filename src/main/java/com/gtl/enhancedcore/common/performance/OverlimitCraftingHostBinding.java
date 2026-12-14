package com.gtl.enhancedcore.common.performance;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Integrates standalone hosts after GTLCore has rebuilt its Transfinite host set. */
final class OverlimitCraftingHostBinding {
    private static final String MIXIN = "com.gtl.enhancedcore.mixin.gtlcore.OverlimitCraftingServiceMixin";
    private static final String FIELD = "gtlcore$transfiniteControllers";
    private static final String SET = "Ljava/util/Set;";

    private OverlimitCraftingHostBinding() {}

    static void postApply(ClassNode target, String mixin) {
        if (!MIXIN.equals(mixin)) return;
        // A regular @Shadow cannot see a field installed by another mixin during preprocessing.
        var field = target.fields.stream().filter(candidate -> candidate.name.equals(FIELD)
                && candidate.desc.equals(SET)).findFirst().orElseThrow();
        var accessor = target.methods.stream().filter(method -> method.name.equals("enhancedcore$transfiniteHosts")
                && method.desc.equals("()" + SET)).findFirst().orElseThrow();
        accessor.instructions.clear();
        accessor.localVariables = null;
        accessor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        accessor.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, target.name, field.name, field.desc));
        accessor.instructions.add(new InsnNode(Opcodes.ARETURN));
        accessor.maxStack = 1;

        var refresh = target.methods.stream().filter(method -> method.name.endsWith("gtlcore$updateTransfiniteControllers")
                && method.desc.equals("(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V"))
                .findFirst().orElseThrow();
        for (var instruction : refresh.instructions.toArray()) {
            if (instruction.getOpcode() != Opcodes.RETURN) continue;
            var addHosts = new InsnList();
            addHosts.add(new VarInsnNode(Opcodes.ALOAD, 0));
            addHosts.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, target.name, "enhancedcore$addOverlimitHosts", "()V", false));
            refresh.instructions.insertBefore(instruction, addHosts);
        }
    }
}

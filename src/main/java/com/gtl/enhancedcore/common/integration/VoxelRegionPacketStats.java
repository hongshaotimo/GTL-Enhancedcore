package com.gtl.enhancedcore.common.integration;

import java.util.Map;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** VoxelRegion 0.1.0: the optional region-operation count is not needed to render a received section. */
public final class VoxelRegionPacketStats {
    private static final String MARKER = "com.gtl.enhancedcore.mixin.performance.client.VoxelRegionPacketStatsMixin";
    private static final String COUNT = "vre$nonAirCount";
    private static final String READY = "vre$countReady";
    private static final String READ_HANDLER = "(Lnet/minecraft/network/FriendlyByteBuf;"
            + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";

    private VoxelRegionPacketStats() {}

    public static void postApply(ClassNode node, String mixin) {
        if (!MARKER.equals(mixin)) return;
        MethodNode packet = null;
        MethodNode getter = null;
        for (MethodNode m : node.methods) {
            if (m.desc.equals(READ_HANDLER) && m.name.endsWith("$vre$afterPacketRead")) packet = m;
            if (m.desc.equals("()I") && m.name.equals("vre$accurateNonAirCount")) getter = m;
        }
        if (packet == null || getter == null
                || node.fields.stream().noneMatch(f -> f.name.equals(COUNT) && f.desc.equals("I"))
                || node.fields.stream().noneMatch(f -> f.name.equals(READY) && f.desc.equals("Z"))) return;
        MethodInsnNode recount = null;
        for (var insn : packet.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals(node.name)
                    && call.name.equals("vre$recount") && call.desc.equals("()V")) {
                if (recount != null) return;
                recount = call;
            }
        }
        if (recount == null) return;

        // Leave packet contents, vanilla's section counters and Radium flags alone. The next
        // query or block change gets an exact count via the adapter's existing recount method.
        InsnList invalidate = new InsnList();
        invalidate.add(new InsnNode(Opcodes.ICONST_M1));
        invalidate.add(new FieldInsnNode(Opcodes.PUTFIELD, node.name, COUNT, "I"));
        invalidate.add(new VarInsnNode(Opcodes.ALOAD, 0));
        invalidate.add(new InsnNode(Opcodes.ICONST_0));
        invalidate.add(new FieldInsnNode(Opcodes.PUTFIELD, node.name, READY, "Z"));
        packet.instructions.insertBefore(recount, invalidate);
        packet.instructions.remove(recount);
        packet.maxStack = Math.max(packet.maxStack, 2);

        InsnList initialize = new InsnList();
        LabelNode ready = new LabelNode();
        initialize.add(new VarInsnNode(Opcodes.ALOAD, 0));
        initialize.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, COUNT, "I"));
        initialize.add(new InsnNode(Opcodes.ICONST_M1));
        initialize.add(new JumpInsnNode(Opcodes.IF_ICMPNE, ready));
        initialize.add(new VarInsnNode(Opcodes.ALOAD, 0));
        initialize.add(recount.clone(Map.of()));
        initialize.add(ready);
        initialize.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        getter.instructions.insert(initialize);
        getter.maxStack = Math.max(getter.maxStack, 2);
    }
}

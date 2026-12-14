package com.gtl.enhancedcore.common.integration;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Replace only the biome plane allocation; keep FTB's exact sampling and padding code. */
public final class FtbMapBiomeScratchBinding {
    public static final String MIXIN = "com.gtl.enhancedcore.mixin.ftbchunks.client.RenderMapImageScratchMixin";
    private static final String SOURCE = "Ldev/ftb/mods/ftbchunks/client/map/ColorsFromRegion;";
    private static final String INIT_DESC = "(Ldev/ftb/mods/ftbchunks/client/map/BiomeBlendMode;"
            + "Ldev/ftb/mods/ftbchunks/client/map/MapRegionData;" + SOURCE + ")[[I";

    private FtbMapBiomeScratchBinding() {}

    public static void bind(ClassNode target, String mixin) {
        if (!MIXIN.equals(mixin)) return;
        for (var method : target.methods) {
            if (!method.name.equals("initColors") || !method.desc.equals(INIT_DESC)) continue;
            MultiANewArrayInsnNode allocation = null;
            for (var instruction : method.instructions) {
                if (instruction instanceof MultiANewArrayInsnNode array && array.dims == 2 && array.desc.equals("[[I")) {
                    if (allocation != null) return;
                    allocation = array;
                }
            }
            if (allocation == null) return;
            method.instructions.insertBefore(allocation, new VarInsnNode(Opcodes.ALOAD, 3));
            method.instructions.set(allocation, new MethodInsnNode(Opcodes.INVOKESTATIC,
                    "com/gtl/enhancedcore/client/performance/map/FtbMapRasterScratch", "biomePlane", "(II" + SOURCE + ")[[I", false));
            method.maxStack = Math.max(method.maxStack, 3);
            return;
        }
    }
}

package com.gtl.enhancedcore.common.structure;

import com.google.common.base.Suppliers;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import org.gtlcore.gtlcore.api.pattern.util.IValueContainer;

/**
 * Integration candidate for GTLCore 1.2.3.4. Only the ordinary activator.
 * Keep upstream limited predicates by reference. Never patch ISA_MILL_2 or global recipe state.
 */
public final class NeutronActivatorY1 {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "neutron_activator");
    public static final String RESOURCE =
            "/data/gtl_enhancedcore/structures/gtl/neutron_activator.pattern.gz";
    private static final RelativeDirection[] AXES =
            {RelativeDirection.RIGHT, RelativeDirection.BACK, RelativeDirection.UP};

    private NeutronActivatorY1() {}

    public static Supplier<BlockPattern> select(Supplier<BlockPattern> nativeFactory) {
        class Selection {
            volatile boolean installed;
            BlockPattern select() {
                BlockPattern nativePattern = nativeFactory.get();
                try {
                    BlockPattern replacement = fit(nativePattern);
                    installed = replacement != nativePattern;
                    if (!installed) GTLEnhancedcore.LOGGER.warn("NVA-Y1: unknown ordinary activator, not replacing");
                    return replacement;
                } catch (IllegalStateException | IllegalArgumentException | UncheckedIOException e) {
                    GTLEnhancedcore.LOGGER.error("NVA-Y1: failed to read local pattern, retaining source layout", e);
                    return nativePattern;
                }
            }
        }
        var choice = new Selection();
        return StructurePatterns.markReplacementWhen(ID, Suppliers.memoize(choice::select), () -> choice.installed);
    }

    private static boolean layout(BlockPattern bp, int layers, int repeatAt, int width, int rows) {
        if (bp == null || !Arrays.equals(AXES, bp.structureDir) || bp.aisleRepetitions.length != layers) return false;
        var cells = ((BlockPatternAccessor) bp).gtlEnhancedcore$getBlockMatches();
        if (cells.length != layers) return false;
        for (int i=0; i<layers; i++) {
            if (cells[i].length != rows || bp.aisleRepetitions[i][0] != (i == repeatAt ? 4 : 1)
                    || bp.aisleRepetitions[i][1] != (i == repeatAt ? 200 : 1)) return false;
            for (var row: cells[i]) if (row.length != width) return false;
        }
        return true;
    }

    private static BlockPattern fit(BlockPattern nativePattern) {
        if (!layout(nativePattern, 3, 1, 5, 5)) return nativePattern;
        var p = ((BlockPatternAccessor) nativePattern).gtlEnhancedcore$getBlockMatches();
        if (!p[0][0][2].isController || p[0][0][0] == p[2][0][0] || p[1][2][2] == p[1][2][1])
            return nativePattern;
        // A, C and F deliberately not regenerated. A owns sensor/accelerator/output/parallel/maintenance;
        // C owns input; F records the native SpeedPipeValue exactly once per repeated layer.
        if (!StructurePatterns.data(RESOURCE).dimensions(9,7,7)) return nativePattern;
        var next = StructurePatterns.start(RESOURCE, AXES[0], AXES[1], AXES[2], 3, 4, 200)
                .where('G', p[0][0][2]).where('A', p[0][0][0]).where('C', p[2][0][0])
                .where('B', p[1][0][0]).where('D', p[0][1][1])
                .where('E', p[1][1][1]).where('F', p[1][2][2])
                .where('S', Predicates.blocks(GTBlocks.CASING_STAINLESS_CLEAN.get()))
                .where('K', Predicates.blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                .where('P', Predicates.air()).where(' ', Predicates.any()).build();
        if (!layout(next, 7, 3, 9, 7)) return nativePattern;
        var c = ((BlockPatternAccessor) next).enhanced$getCenterOffset();
        return c.length >= 3 && c[0] == 4 && c[1] == 0 && c[2] == 1 ? next : nativePattern;
    }

    public static boolean enabled(MultiblockControllerMachine machine) {
        if (!ID.equals(machine.getDefinition().getId()) || !StructurePatterns.usesReplacement(machine.getDefinition()))
            return false;
        var bp = machine.getPattern();
        if (!layout(bp, 7, 3, 9, 7)) return false;
        var offset = ((BlockPatternAccessor) bp).enhanced$getCenterOffset();
        return offset[0] == 4 && offset[1] == 0 && offset[2] == 1;
    }

    /** Server only, called once after the original onStructureFormed(), never per-frame. */
    public static int matchedHeight(MultiblockControllerMachine machine) {
        if (!machine.isFormed() || !enabled(machine)) return 0;
        var context = machine.getMultiblockState().getMatchContext();
        Object counter = context.get("SpeedPipeValue");
        if (!(counter instanceof IValueContainer<?> value) || !(value.getValue() instanceof Integer h)
                || h < 4 || h > 200) return 0;
        int[] r = context.get("gtlcore:matched_repetitions");
        if (r != null && !Arrays.equals(r, new int[]{1,1,1,h,1,1,1})) return 0;
        return h;
    }

    /** Cell-space basis, not a hardcoded yaw. Pattern rows run BACK and aisles repeat UP. */
    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        var a = (BlockPatternAccessor) machine.getPattern();
        var f = machine.getFrontFacing();
        var u = machine.getUpwardsFacing();
        boolean flip = machine.isFlipped();
        return new DraconicModel.Placement(machine.getPos(),
                a.enhanced$chamberOffset(1,0,0,f,u,flip),
                a.enhanced$chamberOffset(0,0,1,f,u,flip),
                a.enhanced$chamberOffset(0,1,0,f,u,flip));
    }
}


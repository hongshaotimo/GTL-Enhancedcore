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

/** The sole fixed RIGHT/UP/BACK replacement for the ordinary desulfurizer. */
public final class DesulfurizerDs01 {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "desulfurizer");
    static final String RESOURCE = "/data/gtl_enhancedcore/structures/desulfurizer_ds01.pattern.gz";
    private static final RelativeDirection[] ORIGINAL = {
            RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT};
    private static final RelativeDirection[] DS01 = {
            RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK};

    private DesulfurizerDs01() {}

    public static Supplier<BlockPattern> select(Supplier<BlockPattern> source) {
        class Selection {
            volatile boolean installed;
            BlockPattern select() {
                var original = source.get();
                try {
                    var next = rewrite(original);
                    if (next != original) {
                        installed = true;
                        return next;
                    }
                    GTLEnhancedcore.LOGGER.warn("DS-01 did not recognize the native desulfurizer grid; leaving it unchanged");
                } catch (IllegalArgumentException | IllegalStateException | UncheckedIOException error) {
                    GTLEnhancedcore.LOGGER.error("DS-01 resource was not usable; leaving the native desulfurizer intact", error);
                }
                return original;
            }
        }
        var selection = new Selection();
        return StructurePatterns.markReplacementWhen(ID, Suppliers.memoize(selection::select), () -> selection.installed);
    }

    private static BlockPattern rewrite(BlockPattern original) {
        var before = ((BlockPatternAccessor) original).gtlEnhancedcore$getBlockMatches();
        if (!Arrays.equals(ORIGINAL, original.structureDir) || before.length != 6
                || original.aisleRepetitions.length != before.length) return original;
        for (int i = 0; i < before.length; i++) {
            if (before[i].length != 6 || original.aisleRepetitions[i][0] != 1
                    || original.aisleRepetitions[i][1] != 1) return original;
            for (var row : before[i]) if (row.length != 12) return original;
        }
        var controller = before[5][1][3];
        var casing = before[3][0][2];
        if (!controller.isController || casing != before[5][1][2] || casing != before[5][1][4]
                || casing == controller || casing.limited.stream().noneMatch(p -> p.minCount == 36)) return original;
        if (!StructurePatterns.data(RESOURCE).dimensions(13, 9, 7))
            throw new IllegalStateException("Unexpected DS-01 grid dimensions");
        var b = StructurePatterns.start(RESOURCE, DS01[0], DS01[1], DS01[2], -1, 1, 1);
        // D is the entire original capability predicate. N adds fixed casing only.
        return b.where('S', controller).where('D', casing)
                .where('B', before[0][0][0]).where('I', before[0][0][5]).where('K', before[0][1][6])
                .where('G', before[1][1][1]).where('X', before[1][1][5]).where('P', before[3][1][3])
                .where('N', Predicates.blocks(GTBlocks.CASING_STAINLESS_CLEAN.get()))
                .where('R', Predicates.blocks(GTBlocks.CASING_TEMPERED_GLASS.get()))
                .where('*', Predicates.air()).where('.', Predicates.any()).build();
    }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        if (!ID.equals(machine.getDefinition().getId())) return null;
        var pattern = machine.getPattern();
        if (pattern == null || !StructurePatterns.usesReplacement(machine.getDefinition())
                || !Arrays.equals(DS01, pattern.structureDir)) return null;
        var p = (BlockPatternAccessor) pattern;
        var c = p.enhanced$getCenterOffset();
        var cells = p.gtlEnhancedcore$getBlockMatches();
        if (cells.length != 7 || cells[0].length != 9 || cells[0][0].length != 13
                || c[0] != 6 || c[1] != 2 || c[2] != 1) return null;
        var f = machine.getFrontFacing();
        var u = machine.getUpwardsFacing();
        boolean flip = machine.isFlipped();
        return new DraconicModel.Placement(machine.getPos(), p.enhanced$chamberOffset(1, 0, 0, f, u, flip),
                p.enhanced$chamberOffset(0, 1, 0, f, u, flip), p.enhanced$chamberOffset(0, 0, 1, f, u, flip));
    }
}

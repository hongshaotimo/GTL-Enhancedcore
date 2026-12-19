package com.gtl.enhancedcore.common.structure;

import com.google.common.base.Suppliers;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

/** LR-01 r2 only. The ordinary cracker and all recipe/coil logic stay native. */
public final class LargeCrackerLr01 {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "large_cracker");
    static final String RESOURCE = "/data/gtl_enhancedcore/structures/large_cracker_lr01.pattern.gz";
    private static final String REVISION_HASH = "0b88a24a9f6101ebed6f441f2690e97e02720acb27bdb606232a74613702fb04";
    private static final RelativeDirection[] ORIGINAL = {RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT};
    private static final RelativeDirection[] AXES = {RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK};

    private LargeCrackerLr01() {}

    public static Supplier<BlockPattern> select(Supplier<BlockPattern> source) {
        class Selection {
            volatile boolean installed;
            BlockPattern load() {
                var old = source.get();
                try {
                    var next = rewrite(old);
                    installed = next != old;
                    if (!installed) GTLEnhancedcore.LOGGER.warn("LR-01 r2: unrecognized original large cracker; using its native structure");
                    return next;
                } catch (RuntimeException | IOException | NoSuchAlgorithmException error) {
                    GTLEnhancedcore.LOGGER.error("LR-01 r2: unreadable or mismatched shape; using native large cracker", error);
                    return old;
                }
            }
        }
        var s = new Selection();
        return StructurePatterns.markReplacementWhen(ID, Suppliers.memoize(s::load), () -> s.installed);
    }

    private static boolean size(BlockPattern p, RelativeDirection[] axes, int w, int h, int d) {
        if (p == null || !Arrays.equals(axes, p.structureDir) || p.aisleRepetitions.length != d) return false;
        var g = ((BlockPatternAccessor) p).gtlEnhancedcore$getBlockMatches();
        if (g.length != d) return false;
        for (int i = 0; i < d; i++) {
            if (g[i].length != h || p.aisleRepetitions[i][0] != 1 || p.aisleRepetitions[i][1] != 1) return false;
            for (var row : g[i]) if (row.length != w) return false;
        }
        return true;
    }

    private static BlockPattern rewrite(BlockPattern old) throws IOException, NoSuchAlgorithmException {
        if (!size(old, ORIGINAL, 9, 7, 13)) return old;
        var p = ((BlockPatternAccessor) old).gtlEnhancedcore$getBlockMatches();
        var hatches = p[0][0][0];
        var coils = p[3][1][2];
        var controller = p[12][0][4];
        if (!controller.isController || hatches != p[12][0][0] || coils != p[3][1][3]
                || hatches.limited.stream().noneMatch(part -> part.minCount == 200)) return old;
        try (var bytes = LargeCrackerLr01.class.getResourceAsStream(RESOURCE)) {
            if (bytes == null || !REVISION_HASH.equals(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes.readAllBytes()))))
                throw new IOException("LR01-2 resource hash mismatch");
        }
        if (!StructurePatterns.data(RESOURCE).dimensions(21, 10, 9)) return old;
        return StructurePatterns.start(RESOURCE, AXES[0], AXES[1], AXES[2], -1, 1, 1)
                .where('S', controller).where('A', hatches).where('K', coils).where('R', p[1][1][2])
                .where('N', Predicates.blocks(GTBlocks.CASING_STAINLESS_CLEAN.get()))
                .where('B', Predicates.blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                .where('P', Predicates.blocks(GTBlocks.CASING_BRONZE_PIPE.get()))
                .where('X', Predicates.blocks(GTBlocks.CASING_STEEL_PIPE.get()))
                .where('*', Predicates.air()).where('.', Predicates.any()).build();
    }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        if (!ID.equals(machine.getDefinition().getId()) || !StructurePatterns.usesReplacement(machine.getDefinition()))
            return null;
        var pattern = machine.getPattern();
        if (!size(pattern, AXES, 21, 10, 9)) return null;
        var p = (BlockPatternAccessor) pattern;
        var c = p.enhanced$getCenterOffset();
        if (c[0] != 10 || c[1] != 2 || c[2] != 0) return null;
        var f = machine.getFrontFacing();
        var u = machine.getUpwardsFacing();
        boolean flip = machine.isFlipped();
        return new DraconicModel.Placement(machine.getPos(), p.enhanced$chamberOffset(1, 0, 0, f, u, flip),
                p.enhanced$chamberOffset(0, 1, 0, f, u, flip), p.enhanced$chamberOffset(0, 0, 1, f, u, flip));
    }
}

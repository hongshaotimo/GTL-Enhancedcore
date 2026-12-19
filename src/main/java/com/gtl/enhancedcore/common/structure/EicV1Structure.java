
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

/** The LuV electric implosion compressor only. Keep the exact source predicate objects and their quotas. */
public final class EicV1Structure {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "electric_implosion_compressor");
    public static final int ANCHOR_X = 5, ANCHOR_Y = 1, ANCHOR_Z = 0;
    private static final int W = 11, H = 8, D = 8;
    private static final String RESOURCE = "/data/gtl_enhancedcore/structures/gtl/electric_implosion_compressor.pattern.gz";
    private static final String SHA = "6c836e040dd2d2a02cc7367fdd7ec37752dc37f695874021e79718251baac8f3";
    private static final RelativeDirection[] AXES = {RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT};

    private EicV1Structure() {}

    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures(); }
    public static boolean target(ResourceLocation id) { return ID.equals(id); }

    public static Supplier<BlockPattern> select(Supplier<BlockPattern> original) {
        var installed = new AtomicBoolean();
        var factory = GtlMegastructurePatterns.wrapFactory(original, old -> {
            try {
                if (sourceMatches(old) && verifiedResource()) {
                    var next = GtlMegastructurePatterns.replace(ID, old);
                    if (replacementMatches(next, old)) {
                        installed.set(true);
                        return next;
                    }
                }
                GTLEnhancedcore.LOGGER.warn("EIC-V1: unknown native layout or predicates; keeping the original electric implosion compressor");
            } catch (RuntimeException | IOException | NoSuchAlgorithmException e) {
                GTLEnhancedcore.LOGGER.error("EIC-V1: could not select the checked layout; keeping the original electric implosion compressor", e);
            }
            return old;
        });
        return StructurePatterns.markReplacementWhen(ID, factory, installed::get);
    }

    private static boolean verifiedResource() throws IOException, NoSuchAlgorithmException {
        try (var in = EicV1Structure.class.getResourceAsStream(RESOURCE)) {
            if (in == null) return false;
            var contents = in.readNBytes(1025);
            return SHA.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents)));
        }
    }

    private static TraceabilityPredicate[][][] grid(BlockPattern p) {
        return ((BlockPatternAccessor) p).gtlEnhancedcore$getBlockMatches();
    }

    private static boolean dimensions(BlockPattern p, int w, int h, int d) {
        if (p == null || !Arrays.equals(AXES, p.structureDir) || p.aisleRepetitions.length != d) return false;
        var g = grid(p);
        if (g.length != d) return false;
        for (int z = 0; z < d; z++) {
            if (g[z].length != h || p.aisleRepetitions[z][0] != 1 || p.aisleRepetitions[z][1] != 1) return false;
            for (var row : g[z]) if (row.length != w) return false;
        }
        return true;
    }

    private static boolean center(BlockPattern p, int x, int y, int z) {
        var c = ((BlockPatternAccessor) p).enhanced$getCenterOffset();
        return c[0] == x && c[1] == y && c[2] == z && grid(p)[z][y][x].isController;
    }

    private static int count(TraceabilityPredicate[][][] g, TraceabilityPredicate same) {
        int n = 0;
        for (var aisle : g) for (var row : aisle) for (var predicate : row) if (predicate == same) n++;
        return n;
    }

    private static boolean offersOnly(SimplePredicate p, Block block) {
        if (block == null || p.candidates == null) return false;
        var candidates = p.candidates.get();
        return candidates != null && candidates.length == 1 && candidates[0].getBlockState().is(block);
    }

    private static boolean fixed(TraceabilityPredicate p, Block block) {
        return p.limited.isEmpty() && p.common.size() == 1 && offersOnly(p.common.getFirst(), block);
    }

    private static Block block(String name) { return ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu", name)); }

    private static boolean sourceMatches(BlockPattern old) {
        if (!dimensions(old, 5, 8, 5) || !center(old, 2, 0, 4)) return false;
        var g = grid(old);
        var robust = GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
        var bank = g[0][0][0];
        return count(g, bank) == 48
                && bank.limited.stream().anyMatch(p -> p.minCount == 40 && p.maxCount < 0 && offersOnly(p, robust))
                && count(g, g[1][1][1]) == 24 && fixed(g[1][1][1], GTBlocks.CASING_TUNGSTENSTEEL_PIPE.get())
                && count(g, g[1][1][2]) == 24 && fixed(g[1][1][2], GTBlocks.FUSION_GLASS.get())
                && count(g, g[0][1][0]) == 24 && fixed(g[0][1][0], block("tungsten_steel_frame"))
                && count(g, g[2][7][2]) == 1 && fixed(g[2][7][2], block("luv_muffler_hatch"));
    }

    private static boolean replacementMatches(BlockPattern next, BlockPattern old) {
        if (!dimensions(next, W, H, D) || !center(next, ANCHOR_X, ANCHOR_Y, D - 1)) return false;
        var g = grid(next);
        var s = grid(old);
        // Identify the retained cases and the separate, non-counting reinforcement.
        return g[7][1][5] == s[4][0][2] && g[7][0][5] == s[0][0][0] && count(g, s[0][0][0]) == 48
                && g[2][7][5] == s[2][7][2] && count(g, s[2][7][2]) == 1
                && count(g, s[1][1][1]) == 24 && count(g, s[1][1][2]) == 24 && count(g, s[0][1][0]) == 24
                && count(g, g[6][0][5]) == 222 && fixed(g[6][0][5], GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
    }

    public static boolean selected(MultiblockControllerMachine machine) {
        if (!target(machine.getDefinition().getId()) || !StructurePatterns.usesReplacement(machine.getDefinition())) return false;
        var p = machine.getPattern();
        return p != null && p.aisleRepetitions.length == D && Arrays.equals(p.structureDir, AXES)
                && center(p, ANCHOR_X, ANCHOR_Y, D - 1);
    }

    /** Authored NORTH/upright/unflipped basis = -LEFT, UP, -FRONT, from the actual matched pattern. */
    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        return selected(machine) ? DraconicModel.Placement.ofPatternOrigin(machine) : null;
    }
}

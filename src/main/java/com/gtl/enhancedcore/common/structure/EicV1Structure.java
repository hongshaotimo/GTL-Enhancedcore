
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
    public static final int ANCHOR_X = 21, ANCHOR_Y = 2, ANCHOR_Z = 24;
    private static final int W = 43, H = 35, D = 25;
    private static final String RESOURCE = "/data/gtl_enhancedcore/structures/gtl/electric_implosion_compressor.pattern.gz";
    private static final String SHA = "13cfc56b8a295e037b960e6f4ad3e31c3c5bf17a9c5c101abb7ad9726ae6af91";
    private static final RelativeDirection[] AXES = {RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT};

    private EicV1Structure() {}

    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures(); }
    public static boolean target(ResourceLocation id) { return ID.equals(id); }

    public static Supplier<BlockPattern> select(Supplier<BlockPattern> original) {
        var installed = new AtomicBoolean();
        var factory = GtlMegastructurePatterns.wrapFactory(original, old -> {
            try {
                boolean nativeOk=sourceMatches(old), digestOk=verifiedResource();
                GTLEnhancedcore.LOGGER.info("EIC-2 selector native={} grid2561={}",nativeOk,digestOk);
                if (nativeOk && digestOk) {
                    var next = GtlMegastructurePatterns.replace(ID, old);
                    if (replacementMatches(next, old)) {
                        installed.set(true);
                        return next;
                    }
                }
                GTLEnhancedcore.LOGGER.warn("EIC-2: unknown native layout or predicates; keeping the original electric implosion compressor");
            } catch (RuntimeException | IOException | NoSuchAlgorithmException e) {
                GTLEnhancedcore.LOGGER.error("EIC-2: could not select the checked layout; keeping the original electric implosion compressor", e);
            }
            return old;
        });
        return StructurePatterns.markReplacementWhen(ID, factory, installed::get);
    }

    private static boolean verifiedResource() throws IOException, NoSuchAlgorithmException {
        try (var in = EicV1Structure.class.getResourceAsStream(RESOURCE)) {
            if (in == null) return false;
            var contents = in.readNBytes(2562);
            if (contents.length != 2561) return false;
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
        for (var aisle : g) for (var row : aisle) for (var predicate : row) if (sameRules(predicate,same)) n++;
        return n;
    }

    private static boolean sameRules(TraceabilityPredicate a,TraceabilityPredicate b) {
        return a==b || a.isController==b.isController&&a.common.equals(b.common)&&a.limited.equals(b.limited);
    }
    private static boolean offersOnly(SimplePredicate p, Block block) {
        if (block == null || p.candidates == null) return false;
        var candidates = p.candidates.get();
        return candidates!=null && candidates.length>0 && java.util.Arrays.stream(candidates).allMatch(c->c!=null&&c.getBlockState().is(block));
    }

    private static boolean fixed(TraceabilityPredicate p, Block block) {
        return p.limited.isEmpty() && !p.common.isEmpty() && p.common.stream().allMatch(q->offersOnly(q,block));
    }

    private static Block block(String name) { return ForgeRegistries.BLOCKS.getValue(new ResourceLocation("gtceu", name)); }

    private static boolean sourceMatches(BlockPattern old) {
        if (!dimensions(old,5,8,5)||!center(old,2,0,4)){
          var gg=grid(old);GTLEnhancedcore.LOGGER.warn("EIC-2 native layout {}, axes {}, center {}",java.util.List.of(gg[0][0].length,gg[0].length,gg.length),java.util.Arrays.toString(old.structureDir),java.util.Arrays.toString(((BlockPatternAccessor)old).enhanced$getCenterOffset()));return false;}
        var g = grid(old);
        var robust = block("robust_machine_casing");
        var bank = g[0][0][0];
        GTLEnhancedcore.LOGGER.info("EIC-2 native census bank={}/quota={}, P={}/{}, G={}/{}, F={}/{}, M={}/{}",count(g,bank),bank.limited.stream().anyMatch(p->p.minCount==40&&p.maxCount<0&&offersOnly(p,robust)),count(g,g[1][1][1]),fixed(g[1][1][1],block("tungstensteel_pipe_casing")),count(g,g[1][1][2]),fixed(g[1][1][2],block("fusion_glass")),count(g,g[0][1][0]),fixed(g[0][1][0],block("tungsten_steel_frame")),count(g,g[2][7][2]),fixed(g[2][7][2],block("luv_muffler_hatch")));
        return count(g, bank) == 48
                && bank.limited.stream().anyMatch(p -> p.minCount == 40 && p.maxCount < 0 && offersOnly(p, robust))
                && count(g, g[1][1][1]) == 24 && fixed(g[1][1][1], block("tungstensteel_pipe_casing"))
                && count(g, g[1][1][2]) == 24 && fixed(g[1][1][2], block("fusion_glass"))
                && count(g, g[0][1][0]) == 24 && fixed(g[0][1][0], block("tungsten_steel_frame"))
                && count(g, g[2][7][2]) == 1 && fixed(g[2][7][2], block("luv_muffler_hatch"));
    }

    private static boolean replacementMatches(BlockPattern next, BlockPattern old) {
        if (!dimensions(next,W,H,D)||!center(next,ANCHOR_X,ANCHOR_Y,D-1)){var gg=grid(next);GTLEnhancedcore.LOGGER.warn("EIC-2 replacement dimensions {}, axes {}, center {}",java.util.List.of(gg[0][0].length,gg[0].length,gg.length),java.util.Arrays.toString(next.structureDir),java.util.Arrays.toString(((BlockPatternAccessor)next).enhanced$getCenterOffset()));return false;}
        var g = grid(next);
        var s = grid(old);
        // Identify the retained cases and the separate, non-counting reinforcement.
        GTLEnhancedcore.LOGGER.info("EIC-2 replacement census controller={}, X={} / {}, M={} / {}, P/G/F={}/{}/{}, T={}/{}",sameRules(g[24][2][21],s[4][0][2]),sameRules(g[24][1][4],s[0][0][0]),count(g,s[0][0][0]),sameRules(g[6][34][21],s[2][7][2]),count(g,s[2][7][2]),count(g,s[1][1][1]),count(g,s[1][1][2]),count(g,s[0][1][0]),count(g,g[13][0][21]),fixed(g[13][0][21],block("robust_machine_casing")));
        return sameRules(g[24][2][21],s[4][0][2]) && sameRules(g[24][1][4],s[0][0][0]) && count(g, s[0][0][0]) == 48
                && sameRules(g[6][34][21],s[2][7][2]) && count(g, s[2][7][2]) == 1
                && count(g, s[1][1][1]) == 24 && count(g, s[1][1][2]) == 24 && count(g, s[0][1][0]) == 24
                && count(g, g[13][0][21]) == 3340 && fixed(g[13][0][21], block("robust_machine_casing"));
    }

    public static boolean selected(MultiblockControllerMachine machine) {
        if (!target(machine.getDefinition().getId()) || !StructurePatterns.usesReplacement(machine.getDefinition())) return false;
        var p = machine.getPattern();
        return p != null && p.aisleRepetitions.length == D && Arrays.equals(p.structureDir, AXES)
                && center(p, ANCHOR_X, ANCHOR_Y, D - 1);
    }

    /** Authored SOUTH/upright basis = LEFT, UP, FRONT, from the actual matched pattern. */
    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        if (!selected(machine)) return null;
        return Eic2Contacts.placement(machine,machine.getFrontFacing(),machine.getUpwardsFacing(),machine.isFlipped());
    }
}

package com.gtl.enhancedcore.common.structure;

import com.google.common.base.Suppliers;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.util.Arrays;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** ASL-1 uses original assembly-line predicates and a single repeatable work section. */
public final class AssemblyLineK1 {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "assembly_line");
    static final String RESOURCE =
            "/data/gtl_enhancedcore/structures/assembly_line/assembly_line_asl1.pattern.gz";
    private static final RelativeDirection[] AXES = {RelativeDirection.BACK, RelativeDirection.UP, RelativeDirection.RIGHT};
    private static final int WORK = 16, MIN_REPEAT = 3, MAX_REPEAT = 15, AISLES = 33;

    private AssemblyLineK1() {}

    public static Supplier<BlockPattern> select(Supplier<BlockPattern> patched) {
        class Selection implements Supplier<BlockPattern> {
            volatile boolean replaced;
            @Override public BlockPattern get() {
                BlockPattern original = patched.get();
                BlockPattern result = fromPatchedVanilla(original);
                replaced = result != original;
                return result;
            }
        }
        var selection = new Selection();
        return StructurePatterns.markReplacementWhen(ID, Suppliers.memoize(selection::get),
                () -> selection.replaced);
    }

    public static boolean nativeLayout(BlockPattern original) {
        var cells = ((BlockPatternAccessor) original).gtlEnhancedcore$getBlockMatches();
        if (cells.length != 3 || !Arrays.equals(AXES, original.structureDir)
                || !repeats(original.aisleRepetitions, 3, 1)) return false;
        for (var aisle : cells) {
            if (aisle.length != 4) return false;
            for (var row : aisle) if (row.length != 3) return false;
        }
        return cells[0][2][0].isController;
    }

    private static BlockPattern fromPatchedVanilla(BlockPattern original) {
        if (!nativeLayout(original)) {
            GTLEnhancedcore.LOGGER.warn("ASL-1: unfamiliar native predicate grid; retaining upstream assembly line");
            return original;
        }
        var cells = ((BlockPatternAccessor) original).gtlEnhancedcore$getBlockMatches();
        var builder = StructurePatterns.start(RESOURCE, AXES[0], AXES[1], AXES[2], WORK, MIN_REPEAT, MAX_REPEAT);
        // Shared simple predicates preserve native limit counting and per-part IO, including
        // optional buffer support. Do not replay the old bottom-corner patch on the new caps.
        return builder.where('S', cells[0][2][0]).where('F', cells[0][0][0])
                .where('I', cells[0][0][1]).where('O', cells[2][0][1])
                .where('D', cells[1][2][0]).where('Y', cells[0][3][1])
                .where('A', cells[0][2][1]).where('G', cells[0][2][2])
                .where('T', cells[0][1][1]).where('R', cells[0][1][0])
                .where('H', Predicates.blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                .where('B', Predicates.blocks(GTBlocks.CASING_ALUMINIUM_FROSTPROOF.get()))
                .where('C', Predicates.blocks(GTBlocks.CASING_STAINLESS_CLEAN.get()))
                .where('W', Predicates.blocks(GTBlocks.CASING_STEEL_GEARBOX.get()))
                .where('K', Predicates.blocks(GTBlocks.CASING_BRONZE_GEARBOX.get()))
                .where('L', designLamp("gtceu:orange_lamp")).where('Q', designLamp("gtceu:white_lamp"))
                .where('.', Predicates.any()).where('*', Predicates.air()).build();
    }

    private static com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate designLamp(String key) {
        var block=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new ResourceLocation(key));
        if(block==null)throw new IllegalStateException("ASL-1 missing lamp "+key);
        var state=block.defaultBlockState()
          .setValue(com.gregtechceu.gtceu.common.block.LampBlock.INVERTED,true)
          .setValue(com.gregtechceu.gtceu.common.block.LampBlock.LIGHT,true)
          .setValue(com.gregtechceu.gtceu.common.block.LampBlock.BLOOM,false);
        return new com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate(
          world->world.getBlockState().is(block),
          org.gtlcore.gtlcore.integration.terminal.StableBlockCandidates.mark(()->new com.lowdragmc.lowdraglib.utils.BlockInfo[]{
            com.gtl.enhancedcore.integration.terminal.LampPlacement.info(state)}));
    }

    private static boolean repeats(int[][] repeats, int length, int middle) {
        if (repeats.length != length) return false;
        for (int i = 0; i < length; i++) {
            if (repeats[i][0] != (i == middle ? MIN_REPEAT : 1)
                    || repeats[i][1] != (i == middle ? MAX_REPEAT : 1)) return false;
        }
        return true;
    }

    public static boolean enabled(MultiblockControllerMachine machine) {
        if (!ID.equals(machine.getDefinition().getId())
                || !com.gtl.enhancedcore.common.config.MachineOverrideConfig.current().replaceOriginalStructures()) return false;
        var pattern = machine.getPattern();
        if (pattern == null || !StructurePatterns.usesReplacement(machine.getDefinition())
                || !repeats(pattern.aisleRepetitions, AISLES, WORK)) return false;
        var access = (BlockPatternAccessor) pattern;
        int[] center = access.enhanced$getCenterOffset();
        var cells = access.gtlEnhancedcore$getBlockMatches();
        return cells.length == AISLES && cells[0].length == 18 && cells[0][0].length == 13
                && center[0] == 0 && center[1] == 4 && center[2] == 15
                && Arrays.equals(AXES, pattern.structureDir);
    }

    public static int matchedInputs(MultiblockControllerMachine machine) {
        if (!machine.isFormed() || !enabled(machine)) return 0;
        var axes = placement(machine);
        int[] matched = machine.getMultiblockState().getMatchContext().get("gtlcore:matched_repetitions");
        if (matched != null) {
            if (matched.length != AISLES || matched[WORK] < MIN_REPEAT || matched[WORK] > MAX_REPEAT) return 0;
            for (int i = 0; i < AISLES; i++) if (i != WORK && matched[i] != 1) return 0;
            int count = matched[WORK] + 1;
            var outlet = BlockPos.of(axes.pos(count, -2, 0));
            return outlet(machine, outlet) ? count : 0;
        }
        // Native fallback and dummy-world matchers can expose only the actual part positions.
        int count = 0;
        for (var pos : machine.getPartPositions()) {
            long local = axes.localCell(pos);
            int x = BlockPos.getX(local);
            if (x < 4 || x > 16 || BlockPos.getY(local) != -2 || BlockPos.getZ(local) != 0
                    || !outlet(machine, pos)) continue;
            if (count != 0) return 0;
            count = x;
        }
        return count;
    }

    private static boolean outlet(MultiblockControllerMachine machine, BlockPos pos) {
        var level = machine.getLevel();
        return level.hasChunkAt(pos) && PartAbility.EXPORT_ITEMS.isApplicable(level.getBlockState(pos).getBlock());
    }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        var p = (BlockPatternAccessor) machine.getPattern();
        var f = machine.getFrontFacing();
        var u = machine.getUpwardsFacing();
        boolean flip = machine.isFlipped();
        return new DraconicModel.Placement(machine.getPos(), p.enhanced$chamberOffset(0, 0, 1, f, u, flip),
                p.enhanced$chamberOffset(0, 1, 0, f, u, flip), p.enhanced$chamberOffset(1, 0, 0, f, u, flip));
    }
}

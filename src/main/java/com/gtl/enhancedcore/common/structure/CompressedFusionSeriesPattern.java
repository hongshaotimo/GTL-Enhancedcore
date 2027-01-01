package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.error.PatternError;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import org.gtlcore.gtlcore.common.block.GTLFusionCasingBlock;

import static com.gtl.enhancedcore.common.registration.MachineRegistrationSupport.requiredBlockBlock;

/** A single full pattern: the native tier trait selects the base and the paid extensions. */
public final class CompressedFusionSeriesPattern {
    private static final String PATH = "/data/gtl_enhancedcore/structures/compressed_fusion_reactor_series.pattern.gz";
    private static final String AIR = "Aabcd";
    public static final int MAX = 5;

    private CompressedFusionSeriesPattern() {}

    private static int requiredStage(char cell) {
        return switch (cell) {
            case 'S', 'E', 'I', 'P', 'B', 'C', 'K', 'F', 'Z', 'k', 'A', ' ' -> 0;
            case 'D', 'L', 'Q', 's', 'l', 'a' -> 2;
            case 'U', 'M', 'R', 't', 'm', 'b' -> 3;
            case 'H', 'N', 'T', 'u', 'n', 'c' -> 4;
            case 'J', 'W', 'X', 'v', 'o', 'd' -> 5;
            default -> throw new IllegalArgumentException("Unknown compressed fusion series cell: " + cell);
        };
    }

    // Native methods preserve the exact material registry and compressed, not ordinary, coils.
    // Only initialized when the registered controller's pattern is requested.
    private static final class Stock {
        static final Block SHELL = GTLFusionCasingBlock.getCasingState(GTValues.LuV);
        static final Block GLASS = requiredBlockBlock("gtceu:fusion_glass");
        static final Block STEEL = requiredBlockBlock("gtceu:solid_machine_casing");
        static final Block CLEAN = requiredBlockBlock("gtceu:clean_machine_casing");
        static final Map<Character, Block> FIXED = Map.ofEntries(
                Map.entry('B', GLASS),
                Map.entry('C', SHELL),
                Map.entry('D', GTLFusionCasingBlock.getCasingState(GTValues.ZPM)),
                Map.entry('U', GTLFusionCasingBlock.getCasingState(GTValues.UV)),
                Map.entry('H', GTLFusionCasingBlock.getCasingState(GTValues.UHV)),
                Map.entry('J', GTLFusionCasingBlock.getCasingState(GTValues.UEV)),
                Map.entry('K', GTLFusionCasingBlock.getCompressedCoilState(GTValues.LuV)),
                Map.entry('L', GTLFusionCasingBlock.getCompressedCoilState(GTValues.ZPM)),
                Map.entry('M', GTLFusionCasingBlock.getCompressedCoilState(GTValues.UV)),
                Map.entry('N', GTLFusionCasingBlock.getCompressedCoilState(GTValues.UHV)),
                Map.entry('W', GTLFusionCasingBlock.getCompressedCoilState(GTValues.UEV)),
                Map.entry('F', GTLFusionCasingBlock.getFrameState(GTValues.LuV)),
                Map.entry('Q', GTLFusionCasingBlock.getFrameState(GTValues.ZPM)),
                Map.entry('R', GTLFusionCasingBlock.getFrameState(GTValues.UV)),
                Map.entry('T', GTLFusionCasingBlock.getFrameState(GTValues.UHV)),
                Map.entry('X', GTLFusionCasingBlock.getFrameState(GTValues.UEV)),
                Map.entry('Z', STEEL), Map.entry('s', STEEL), Map.entry('t', STEEL),
                Map.entry('u', STEEL), Map.entry('v', STEEL),
                Map.entry('k', CLEAN), Map.entry('l', CLEAN), Map.entry('m', CLEAN),
                Map.entry('n', CLEAN), Map.entry('o', CLEAN));
    }

    public static BlockPattern full(MultiblockMachineDefinition definition) {
        var factory = StructurePatterns.start(PATH);
        Stock.FIXED.forEach((symbol, block) -> factory.where(symbol, Predicates.blocks(block)));
        for (int i = 0; i < AIR.length(); i++) factory.where(AIR.charAt(i), Predicates.air());
        var shell = Predicates.blocks(Stock.SHELL);
        var energy = PartAbility.INPUT_ENERGY.getBlockRange(GTValues.LuV, GTValues.MAX).toArray(Block[]::new);
        var laser = PartAbility.INPUT_LASER.getBlockRange(GTValues.LuV, GTValues.MAX).toArray(Block[]::new);
        // These 54 sockets and the controller are all in the constant group, exactly as native
        // compressed functions require. Keep I as either fluid ability, and never require E, I or P
        // to be populated just to form the shape.
        return factory.where('S', Predicates.controller(Predicates.blocks(new IMachineBlock[]{definition.get()})))
                .where('E', shell.or(Predicates.blocks(energy)).or(Predicates.blocks(laser).setPreviewCount(16)))
                .where('I', shell.or(Predicates.abilities(PartAbility.IMPORT_FLUIDS))
                        .or(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setPreviewCount(16)))
                .where('P', shell.or(Predicates.abilities(PartAbility.PARALLEL_HATCH)
                        .setMaxGlobalLimited(1).setPreviewCount(1)))
                .build();
    }

    private static final class Layout {
        static final StructureData DATA = StructurePatterns.data(PATH);
        static final StructureTierLayout TIERS = new StructureTierLayout(1, MAX,
                () -> Objects.requireNonNull(GTLEnhancedcoreMachines.getCompressedFusionReactorSeries())
                        .getPatternFactory().get(),
                (aisle, row, column) -> requiredStage((char) DATA.symbol(column, row, aisle)));
    }

    public static StructureTierLayout layout() { return Layout.TIERS; }

    // Decode a numeric ADD layout coordinate; geometry itself is always loaded from its resource.
    private static final java.util.function.IntUnaryOperator PACKED_DEPTH = StructureTierLayout.Companion::aisle;

    private static char symbol(int packed) {
        var codec = StructureTierLayout.Companion;
        return (char) Layout.DATA.symbol(codec.column(packed), codec.row(packed), PACKED_DEPTH.applyAsInt(packed));
    }

    private static final class Sockets {
        static final int[] ENERGY = Arrays.stream(layout().cells(0)).filter(c -> symbol(c) == 'E').toArray();
        static final java.util.List<Set<Block>> ALLOWED = java.util.stream.IntStream.rangeClosed(GTValues.LuV, GTValues.UEV)
                .mapToObj(CompressedFusionSeriesPattern::allowedInputBlocks).toList();
    }

    private static Set<Block> allowedInputBlocks(int voltage) {
        var allowed = new HashSet<>(PartAbility.INPUT_ENERGY.getBlockRange(voltage, GTValues.MAX));
        allowed.addAll(PartAbility.INPUT_LASER.getBlockRange(voltage, GTValues.MAX));
        return FusionGridSockets.withEquivalents(allowed);
    }

    // Read-only stage and energy preflight. Never mutate the ADD ledger or inspect an unloaded block.
    public static int present(CompressedFusionSeriesMachine machine, int maximum, boolean flipped) {
        var level = machine.getLevel();
        for (int stage = 2; stage <= maximum; stage++) {
            for (int cell : layout().cells(stage)) {
                var pos = layout().position(cell, machine, flipped);
                if (!level.hasChunkAt(pos)) return -1;
                var state = level.getBlockState(pos);
                char key = symbol(cell);
                if (AIR.indexOf(key) >= 0 ? !state.isAir() : !state.is(Stock.FIXED.get(key))) return stage - 1;
            }
        }
        return maximum;
    }

    public static Component energyError(int stage) {
        return Component.translatable("gui.gtl_enhancedcore.compressed_fusion_series.energy",
                GTValues.VN[GTValues.LuV + stage - 1], GTValues.VN[GTValues.MAX]);
    }

    public static boolean acceptsEnergy(CompressedFusionSeriesMachine machine, int stage, boolean flipped) {
        var allowed = Sockets.ALLOWED.get(stage - 1);
        var level = machine.getLevel();
        for (int cell : Sockets.ENERGY) {
            var pos = layout().position(cell, machine, flipped);
            if (!level.hasChunkAt(pos)) return false;
            var block = level.getBlockState(pos).getBlock();
            if (block != Stock.SHELL && !allowed.contains(block)) return false;
        }
        return true;
    }

    public static boolean validateStage(CompressedFusionSeriesMachine machine) {
        var state = machine.getMultiblockState();
        var trait = machine.getStructureTierTrait();
        int active = trait.getStructureTier();
        int unlocked = trait.getUnlockedTier();
        boolean flip = state.isNeededFlip();
        int complete = present(machine, active == 0 ? unlocked : active, flip);
        if (complete < 0) {
            state.setError(com.gregtechceu.gtceu.api.pattern.MultiblockState.UNLOAD_ERROR);
            return false;
        }
        if (active > complete) {
            // Let GT invalidate and clear an in-flight higher-level recipe before any downgrade.
            state.setError(new PatternError());
            return false;
        }
        if (!acceptsEnergy(machine, complete, flip)) {
            state.setError(new PatternError() {
                @Override public Component getErrorInfo() { return energyError(complete); }
            });
            return false;
        }
        return true;
    }
}

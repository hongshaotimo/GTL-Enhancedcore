package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.error.PatternError;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import static com.gtl.enhancedcore.common.registration.MachineRegistrationSupport.requiredBlockBlock;

/** A single full pattern: the native tier trait selects the base and the paid extensions. */
public final class FusionSeriesPattern {
    private static final String PATH = "/data/gtl_enhancedcore/structures/fusion_reactor_series.pattern.gz";
    private static final String AIR = "AVWXY";
    public static final int MAX = 5;

    private FusionSeriesPattern() {}

    private static int requiredStage(char cell) {
        return switch (cell) {
            case 'S', 'E', 'I', 'O', 'C', 'K', 'B', 'T', 'A', 'G', ' ' -> 0;
            case 'D', 'L', 'd', 'r', 'V' -> 2;
            case 'F', 'M', 'f', 's', 'W' -> 3;
            case 'H', 'N', 'h', 't', 'X' -> 4;
            case 'J', 'P', 'j', 'u', 'Y' -> 5;
            default -> throw new IllegalArgumentException("Unknown series cell: " + cell);
        };
    }

    // Resolve blocks only when the registry has finished, never during static machine registration.
    private static final class Stock {
        static final Block SHELL = requiredBlockBlock("gtceu:fusion_casing");
        static final Block CLEAN = requiredBlockBlock("gtceu:clean_machine_casing");
        static final Block STEEL = requiredBlockBlock("gtceu:solid_machine_casing");
        static final Map<Character, Block> FIXED = Map.ofEntries(
                Map.entry('C', SHELL),
                Map.entry('D', requiredBlockBlock("gtceu:fusion_casing_mk2")),
                Map.entry('F', requiredBlockBlock("gtceu:fusion_casing_mk3")),
                Map.entry('H', requiredBlockBlock("gtlcore:fusion_casing_mk4")),
                Map.entry('J', requiredBlockBlock("gtlcore:fusion_casing_mk5")),
                Map.entry('K', requiredBlockBlock("gtceu:superconducting_coil")),
                Map.entry('L', requiredBlockBlock("gtceu:fusion_coil")),
                Map.entry('M', requiredBlockBlock("gtceu:fusion_coil")),
                Map.entry('N', requiredBlockBlock("gtlcore:advanced_fusion_coil")),
                Map.entry('P', requiredBlockBlock("gtlcore:fusion_coil_mk2")),
                Map.entry('B', CLEAN), Map.entry('d', CLEAN), Map.entry('f', CLEAN),
                Map.entry('h', CLEAN), Map.entry('j', CLEAN),
                Map.entry('T', STEEL), Map.entry('r', STEEL), Map.entry('s', STEEL),
                Map.entry('t', STEEL), Map.entry('u', STEEL));
    }

    public static BlockPattern full(MultiblockMachineDefinition definition) {
        var factory = StructurePatterns.start(PATH);
        Stock.FIXED.forEach((key, block) -> factory.where(key, Predicates.blocks(block)));
        for (int i = 0; i < AIR.length(); i++) factory.where(AIR.charAt(i), Predicates.air());
        // Count the same I/E predicates globally. The union only finds possible input locations;
        // validateStage reproduces getBlockRange separately for the actual stage, never the unlocked one.
        var shell = Predicates.blocks(Stock.SHELL);
        var inputs = new java.util.ArrayList<>(PartAbility.INPUT_ENERGY.getBlockRange(GTValues.LuV, GTValues.UEV));
        if (SocketIds.ADAPTIVE != null && !SocketIds.ADAPTIVE.defaultBlockState().isAir()) inputs.add(SocketIds.ADAPTIVE);
        return factory.where('S', Predicates.controller(Predicates.blocks(new IMachineBlock[]{definition.get()})))
                .where('G', Predicates.blocks(requiredBlockBlock("gtceu:fusion_glass")).or(shell))
                .where('E', shell.or(Predicates.blocks(inputs.toArray(Block[]::new)).setMinGlobalLimited(1).setPreviewCount(16)))
                .where('I', shell.or(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMinGlobalLimited(2)))
                .where('O', shell.or(Predicates.abilities(PartAbility.EXPORT_FLUIDS)))
                .build();
    }

    private static final class Layout {
        static final StructureData DATA = StructurePatterns.data(PATH);
        static final StructureTierLayout TIERS = new StructureTierLayout(1, MAX,
                () -> Objects.requireNonNull(GTLEnhancedcoreMachines.getFusionReactorSeries())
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

    // Only the input block is eligible: the differently registered adaptive laser is not an energy socket.
    private static final class SocketIds {
        static final Block ADAPTIVE = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(
                new net.minecraft.resources.ResourceLocation("gtmadvancedhatch", "adaptive_net_energy_input_hatch"));
    }

    // Load the optional hatch class only after its exact registered block has matched.
    private static final class AdaptiveGrant {
        static boolean accepts(com.gregtechceu.gtceu.api.machine.MetaMachine machine, int minimum) {
            if (!(machine instanceof com.xingmot.gtmadvancedhatch.common.machines.adaptivehatch.AdaptiveNetEnergyHatchPartMachine hatch))
                return false;
            int tier = hatch.getTier();
            // Both supported hatch versions reset the granted tier to ULV when disconnected.
            // Do not link the newer grantedAmount() method; fix10 does not export it.
            return hatch.getNet_uuid() != null && hatch.getFrequency() != 0
                    && tier >= minimum && tier <= maxInputTier(minimum)
                    && hatch.energyContainer.getInputVoltage() >= GTValues.V[minimum]
                    && hatch.energyContainer.getInputAmperage() > 0;
        }
    }

    private static final class Sockets {
        static final java.util.List<Set<Block>> ALLOWED = java.util.stream.IntStream.rangeClosed(GTValues.LuV, GTValues.UEV)
                .mapToObj(t -> FusionGridSockets.withEquivalents(PartAbility.INPUT_ENERGY.getBlockRange(t, maxInputTier(t))))
                .toList();
        static final int[] ENERGY = Arrays.stream(layout().cells(0)).filter(c -> symbol(c) == 'E').toArray();
    }

    // Read-only preflight for the two different upstream energy windows. Do not call the native
    // activation function here: that would mutate payments, matched positions or active blocks.
    // Return -1 for unloaded space rather than silently treating an unloaded upgrade as absent.
    public static int present(FusionSeriesMachine machine, int maximum, boolean flipped) {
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

    public static int maxInputTier(int voltageTier) {
        return voltageTier <= GTValues.UV ? GTValues.UV : GTValues.UEV;
    }

    public static Component energyError(int stage) {
        int voltage = GTValues.LuV + stage - 1;
        return Component.translatable("gui.gtl_enhancedcore.fusion_series.energy",
                GTValues.VN[voltage], GTValues.VN[maxInputTier(voltage)]);
    }

    public static boolean acceptsEnergy(FusionSeriesMachine machine, int stage, boolean flipped) {
        int voltage = GTValues.LuV + stage - 1;
        var allowed = Sockets.ALLOWED.get(stage - 1);
        var level = machine.getLevel();
        boolean found = false;
        for (int cell : Sockets.ENERGY) {
            var pos = layout().position(cell, machine, flipped);
            if (!level.hasChunkAt(pos)) return false;
            var block = level.getBlockState(pos).getBlock();
            if (block == Stock.SHELL) continue;
            if (block == SocketIds.ADAPTIVE && !block.defaultBlockState().isAir()) {
                // This hatch has one registry ID; its real tier comes from the connected terminal.
                if (!AdaptiveGrant.accepts(com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, pos),voltage)) return false;
            } else if (!allowed.contains(block)) return false;
            found = true;
        }
        return found;
    }

    public static boolean validateStage(FusionSeriesMachine machine) {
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
            // Require the normal invalidation path. Never run a high-tier in-flight job at a lower tier.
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

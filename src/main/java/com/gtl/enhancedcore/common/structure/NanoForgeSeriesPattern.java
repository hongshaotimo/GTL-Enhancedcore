package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatchMachine;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.config.GalaxyConnectionConfig;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyConnectionHatch;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import static com.gtl.enhancedcore.common.registration.MachineRegistrationSupport.requiredBlockBlock;

/** NFS-H1 native format: a master block pattern plus a non-virtual ADD stage mask. */
public final class NanoForgeSeriesPattern {
    public static final int W = 100, H = 157, D = 101, X = 50, Y = 80, Z = 73, MAX = 4;
    private static final String STEM = "/data/gtl_enhancedcore/structures/nano_forge_series";
    private static final ResourceLocation LEGACY_CORE = new ResourceLocation("gtceu", "nano_core");
    private NanoForgeSeriesPattern() {}

    private static final class Stock {
        static final Block NAQ = requiredBlockBlock("gtlcore:naquadah_alloy_casing");
        static final Block HYPER = requiredBlockBlock("gtlcore:hyper_mechanical_casing");
        static final Block CYAN = requiredBlockBlock("gtceu:cyan_lamp");
        static final Block WHITE = requiredBlockBlock("gtceu:white_lamp");
        static final Map<Character, Block> FIXED = Map.ofEntries(
                Map.entry('A', requiredBlockBlock("gtceu:computer_heat_vent")),
                Map.entry('B', CYAN), Map.entry('C', requiredBlockBlock("gtceu:high_power_casing")),
                Map.entry('D', HYPER), Map.entry('E', requiredBlockBlock("gtceu:superconducting_coil")),
                Map.entry('F', WHITE), Map.entry('G', requiredBlockBlock("gtlcore:advanced_assembly_line_unit")),
                Map.entry('H', HYPER), Map.entry('I', requiredBlockBlock("gtlcore:iridium_casing")),
                Map.entry('J', requiredBlockBlock("gtlcore:molecular_casing")), Map.entry('K', NAQ),
                Map.entry('L', requiredBlockBlock("kubejs:containment_field_generator")),
                Map.entry('M', requiredBlockBlock("kubejs:force_field_glass")),
                Map.entry('N', requiredBlockBlock("kubejs:molecular_coil")),
                Map.entry('O', requiredBlockBlock("kubejs:neutronium_pipe_casing")),
                Map.entry('P', requiredBlockBlock("kubejs:spacetime_assembly_line_casing")),
                Map.entry('r', requiredBlockBlock("gtceu:ruridit_frame")),
                Map.entry('s', requiredBlockBlock("gtceu:solid_machine_casing")),
                Map.entry('t', requiredBlockBlock("gtceu:laminated_glass")),
                Map.entry('u', requiredBlockBlock("gtceu:assembly_line_casing")),
                Map.entry('v', requiredBlockBlock("gtceu:clean_machine_casing")));
    }
    public static boolean terminalGalaxyConfigured() { return GalaxyConnectionConfig.allows(LEGACY_CORE); }

    private static TraceabilityPredicate sockets(boolean terminal) {
        var primary = terminal ? Stock.HYPER : Stock.NAQ;
        var secondary = Stock.HYPER;
        var rule = Predicates.blocks(primary)
                .or(Predicates.abilities(PartAbility.IMPORT_ITEMS))
                .or(Predicates.abilities(PartAbility.EXPORT_ITEMS))
                .or(Predicates.abilities(PartAbility.IMPORT_FLUIDS))
                .or(Predicates.abilities(PartAbility.INPUT_LASER));
        if (!terminal) rule = rule.or(Predicates.blocks(secondary).setPreviewCount(0));
        var target = GTLEnhancedcoreMachines.getGalaxyTargetHatch();
        return target == null || !terminalGalaxyConfigured() ? rule
                : rule.or(Predicates.blocks(target.getBlock()).setPreviewCount(0));
    }

    private static TraceabilityPredicate literal(Block block) {
        if (block != Stock.CYAN && block != Stock.WHITE) return Predicates.blocks(block);
        BlockState visual = block.defaultBlockState();
        for (String key : new String[]{"inverted","lit","bloom","powered"}) {
            var p = block.getStateDefinition().getProperty(key);
            if (p instanceof BooleanProperty b) visual = visual.setValue(b, key.equals("inverted") || key.equals("lit"));
        }
        final BlockState sample = visual;
        return new TraceabilityPredicate(s -> s.getBlockState().is(block),
                org.gtlcore.gtlcore.integration.terminal.StableBlockCandidates.mark(
                        () -> new BlockInfo[]{com.gtl.enhancedcore.integration.terminal.LampPlacement.info(sample)}));
    }
    public static BlockPattern full(MultiblockMachineDefinition definition) {
        // A paid ADD layer must not contain global/layer counters. The three new ports
        // still accept a thread hatch, but the full-machine cap is checked in socketsError.
        // Give the base ports the native counter so generic port decorators see the
        // declared thread ability and will not inject it into paid-layer predicates.
        var builder = FactoryBlockPattern.start();
        var shape = StructurePatterns.data(STEM + ".pattern.gz");
        var mask = StructurePatterns.data(STEM + ".stages.gz");
        int[] depth = {0};
        shape.forEachAisle(rows -> {
            int z = depth[0]++;
            for (int y = 0; y < rows.length; y++) {
                String row = rows[y];
                for (int x = row.indexOf('#'); x >= 0; x = row.indexOf('#', x + 1)) {
                    if (mask.symbol(x, y, z) == '4') {
                        char[] marked = rows[y].toCharArray();
                        marked[x] = '!';
                        rows[y] = new String(marked);
                    }
                }
            }
            builder.aisle(rows);
        });
        builder.where(' ', Predicates.any());
        Stock.FIXED.forEach((symbol, block) -> builder.where(symbol, literal(block)));
        return builder.where('@', Predicates.controller(Predicates.blocks(new IMachineBlock[]{definition.get()})))
                .where('#', sockets(false).or(Predicates.abilities(ThreadHatchMachine.THREAD_HATCH)
                        .setMaxGlobalLimited(1).setPreviewCount(0)))
                .where('!', sockets(true).or(Predicates.abilities(ThreadHatchMachine.THREAD_HATCH)
                        .setPreviewCount(0))).build();
    }

    private static final class Mask {
        static final StructureData SHAPE = StructurePatterns.data(STEM + ".pattern.gz");
        static final StructureData STAGE = StructurePatterns.data(STEM + ".stages.gz");
        static final StructureTierLayout NATIVE = create();
        private static StructureTierLayout create() {
            if (!SHAPE.dimensions(W,H,D) || !STAGE.dimensions(W,H,D)
                    || SHAPE.symbol(X,Y,Z) != '@' || STAGE.symbol(X,Y,Z) != '1')
                throw new IllegalStateException("Wrong NFS-H1 anchor or dimensions");
            return new StructureTierLayout(1, MAX,
                    () -> Objects.requireNonNull(GTLEnhancedcoreMachines.getNanoForgeSeries()).getPatternFactory().get(),
                    (aisle,row,col) -> switch (STAGE.symbol(col,row,aisle)) {
                        case ' ', '1' -> 0;
                        case '2' -> 2;
                        case '3' -> 3;
                        case '4' -> 4;
                        default -> throw new IllegalArgumentException("Bad NFS-H1 stage atlas");
                    });
        }
    }
    public static StructureTierLayout layout() { return Mask.NATIVE; }
    // Decode a numeric ADD layout coordinate; geometry itself is always loaded from its resource.
    private static final java.util.function.IntUnaryOperator PACKED_DEPTH = StructureTierLayout.Companion::aisle;

    private static char symbol(int packed) {
        var api = StructureTierLayout.Companion;
        return (char) Mask.SHAPE.symbol(api.column(packed), api.row(packed), PACKED_DEPTH.applyAsInt(packed));
    }
    private static final class Ports {
        static final int[] MAIN = Arrays.stream(layout().cells(0)).filter(p -> symbol(p) == '#').toArray();
        static final int[] LATE = Arrays.stream(layout().cells(MAX)).filter(p -> symbol(p) == '#').toArray();
        static final int[] ALL = IntStream.concat(Arrays.stream(MAIN), Arrays.stream(LATE)).toArray();
    }
    /** Payment cells are shared across all four phases and cannot disappear on promotion. */
    public static boolean isSharedPort(NanoForgeSeriesMachine machine,net.minecraft.core.BlockPos p) {
        for (int cell:Ports.MAIN) if (layout().position(cell,machine,machine.isFlipped()).equals(p)) return true;
        return false;
    }

    private static boolean stockPart(Block block) {
        return PartAbility.IMPORT_ITEMS.isApplicable(block) || PartAbility.EXPORT_ITEMS.isApplicable(block)
                || PartAbility.IMPORT_FLUIDS.isApplicable(block) || PartAbility.INPUT_LASER.isApplicable(block);
    }
    private static boolean galaxy(Block block) {
        var target = GTLEnhancedcoreMachines.getGalaxyTargetHatch();
        return target != null && target.getBlock() == block;
    }

    public static Component socketsError(NanoForgeSeriesMachine machine, int stage, boolean flip) {
        Level level = machine.getLevel();
        var unloaded = Component.translatable("gui.gtl_enhancedcore.nano_forge_series.unloaded");
        if (level == null) return unloaded;
        boolean terminal = stage == MAX;
        boolean staging = !terminal && machine.getStructureTierTrait().getUnlockedTier() == MAX;
        var ports = terminal ? Ports.ALL : Ports.MAIN;
        int threadHatches = 0;
        for(int index = 0; index < ports.length; index++) {
            var p = layout().position(ports[index], machine, flip);
            if (!level.hasChunkAt(p)) return unloaded;
            var b = level.getBlockState(p).getBlock();
            if (ThreadHatchMachine.THREAD_HATCH.isApplicable(b)) {
                if (++threadHatches > 1)
                    return Component.translatable("tooltip.gtl_enhancedcore.thread_hatch.placement");
                continue;
            }
            boolean special = galaxy(b);
            boolean gal = special && terminalGalaxyConfigured();
            boolean late = index >= Ports.MAIN.length;
            // Already-formed 21 shared ports may keep legal naquadah casing after terminal promotion.
            // Only the three newly available positions require hyper casing or an eligible functional hatch.
            boolean right = !late && b == Stock.NAQ || (terminal || staging) && (b == Stock.HYPER || gal);
            if (!right && (special || !stockPart(b))) {
                String key = !terminal ? "ports" : late ? "ports_new" : "ports_shared";
                return Component.translatable("gui.gtl_enhancedcore.nano_forge_series." + key, p.getX(),p.getY(),p.getZ());
            }
        }
        return null;
    }

    /** ADD upper-cell checks have a temporary context. GT receives live parts at exactly the effective tier. */
    public static void normalizeParts(NanoForgeSeriesMachine machine, int tier, boolean flip) {
        Set<IMultiPart> parts = machine.getMultiblockState().getMatchContext()
                .getOrCreate("parts", ObjectOpenHashSet<IMultiPart>::new);
        parts.removeIf(p -> p instanceof GalaxyConnectionHatch || upper(machine,p,flip));
        if (tier != MAX || socketsError(machine, MAX, flip) != null) return;
        for (int cell : Ports.ALL) {
            var p = layout().position(cell, machine, flip);
            if (MetaMachine.getMachine(machine.getLevel(),p) instanceof IMultiPart part) parts.add(part);
        }
    }
    private static boolean upper(NanoForgeSeriesMachine machine, IMultiPart part, boolean flip) {
        for (int cell : Ports.LATE) if (layout().position(cell,machine,flip).equals(part.self().getPos())) return true;
        return false;
    }
}


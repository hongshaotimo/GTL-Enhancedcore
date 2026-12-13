package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.mixin.gtceu.MultiblockMachineDefinitionAccessor;
import com.hepdd.gtmthings.api.misc.WirelessEnergyManager;
import com.gtladd.gtladditions.common.machine.multiblock.controller.ExoticChemicalComplex;
import com.gtladd.gtladditions.common.machine.multiblock.controller.mutable.MutableSuprachronalAssemblyLineMachine;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import com.gtladd.gtladditions.common.machine.multiblock.structure.layout.ExoticChemicalBlockLayout;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;
import static com.gregtechceu.gtceu.api.pattern.Predicates.controller;
import static com.gregtechceu.gtceu.api.pattern.Predicates.air;

/** The real ADD unit layout and a compact module-free assembly line with a cloud data hatch. */
@Mod("enhancedcore_audit")
public final class IvAddOrdersFixture {
    public static MutableSuprachronalAssemblyLineMachine supra;
    public static ExoticChemicalComplex exotic;
    public static MESuperPatternBufferPartMachine supraBuffer, coreBuffer, lockedBuffer;

    public static void setup(ServerLevel level) {
        var buffer = block("gtladditions:me_super_pattern_buffer");
        var definition = (MultiblockMachineDefinition)GTRegistries.MACHINES.get(new ResourceLocation("gtceu", "suprachronal_assembly_line"));
        var compact = FactoryBlockPattern.start()
                .aisle("C C", "CSC", "CBC")
                .aisle("CCC", "CDC", "CPC")
                .aisle("CCC", "CEC", "CMC")
                .where(' ', air())
                .where('C', blocks(block("gtceu:solid_machine_casing")))
                .where('S', controller(blocks(definition.get())))
                .where('B', blocks(buffer))
                .where('D', blocks(block("gtladditions:cloud_data_hatch")))
                .where('P', blocks(block("gtceu:luv_parallel_hatch")))
                .where('E', blocks(block("gtceu:zpm_energy_input_hatch")))
                .where('M', blocks(block("gtceu:auto_maintenance_hatch"))).build();
        ((MultiblockMachineDefinitionAccessor)definition).gtlEnhancedcore$setPatternFactory(() -> compact);
        var shape = definition.getMatchingShapes().getFirst().getBlocks();
        for (int x = 0; x < shape.length; x++) for (int y = 0; y < shape[x].length; y++) for (int z = 0; z < shape[x][y].length; z++) {
            var pos = new BlockPos(x, 98 + y, z);
            place(level, pos, shape[x][y][z].getBlockState());
            if (MetaMachine.getMachine(level, pos) instanceof MutableSuprachronalAssemblyLineMachine machine) supra = machine;
            if (MetaMachine.getMachine(level, pos) instanceof MESuperPatternBufferPartMachine part) supraBuffer = part;
        }
        var start = new BlockPos(160, 120, 60);
        place(level, start, block("gtladditions:exotic_chemical_complex").defaultBlockState());
        exotic = (ExoticChemicalComplex)MetaMachine.getMachine(level, start);
        var layout = ExoticChemicalBlockLayout.INSTANCE.getTiers();
        var ports = ExoticChemicalBlockLayout.INSTANCE.getPortOwners();
        int coreCell = ports.entrySet().stream().filter(entry -> entry.getValue() == 0).mapToInt(Map.Entry::getKey).min().orElseThrow();
        int lockedCell = ports.entrySet().stream().filter(entry -> entry.getValue() == 1).mapToInt(Map.Entry::getKey).min().orElseThrow();
        var states = new LinkedHashMap<BlockPos, BlockState>();
        for (int tier = 0; tier <= 1; tier++) for (int cell : layout.cells(tier)) {
            var pos = layout.position(cell, exotic, false);
            if (pos.equals(start)) continue;
            var predicate = layout.predicate(cell);
            if (predicate.isAir()) continue;
            BlockState state;
            if (cell == coreCell || cell == lockedCell) state = buffer.defaultBlockState();
            else {
                var candidates = new ArrayList<BlockState>();
                for (var choices : java.util.List.of(predicate.common, predicate.limited)) for (var choice : choices)
                    if (choice.candidates != null) for (var candidate : choice.candidates.get()) candidates.add(candidate.getBlockState());
                state = candidates.stream().min(Comparator.comparingInt(option -> PartAbility.MAINTENANCE.isApplicable(option.getBlock())
                        && option.getBlock() != block("gtceu:auto_maintenance_hatch") ? 1 : 0)).orElseThrow(
                        () -> new IllegalStateException("No candidate at " + pos + " cell " + cell));
            }
            if (!state.isAir()) states.put(pos, state);
        }
        states.forEach((pos, state) -> place(level, pos, state));
        coreBuffer = (MESuperPatternBufferPartMachine)MetaMachine.getMachine(level, layout.position(coreCell, exotic, false));
        lockedBuffer = (MESuperPatternBufferPartMachine)MetaMachine.getMachine(level, layout.position(lockedCell, exotic, false));
    }

    public static void fundExotic(ServerLevel level) {
        var player = FakePlayerFactory.getMinecraft(level);
        exotic.onMachinePlaced(player, ItemStack.EMPTY);
        WirelessEnergyManager.addEUToGlobalEnergyMap(player.getUUID(), BigInteger.valueOf(100_000_000), exotic);
        exotic.refreshTier();
    }

    public static BigInteger balance() {
        return WirelessEnergyManager.getUserEU(exotic.getUuid());
    }

    private static void place(ServerLevel level, BlockPos pos, BlockState state) {
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        level.setBlock(pos, state, 2 | 16);
    }

    private static Block block(String id) {
        var key = new ResourceLocation(id);
        var block = ForgeRegistries.BLOCKS.getValue(key);
        if (block == null || block.defaultBlockState().isAir()) throw new IllegalArgumentException(id);
        return block;
    }
}

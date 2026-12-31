package com.gtl.enhancedcore.audit;

import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.blockentity.storage.DriveBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gtl.enhancedcore.common.machine.dt3.Dt3Machine;
import com.gtl.enhancedcore.common.structure.Dt3Pattern;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.stream.Stream;

/** Single-use fixture in the audit's fresh flat world. Called on server tick END. */
final class Dt3Fixture {
    static final BlockPos P = new BlockPos(128, 81, 100);
    static final List<BlockPos> coils = new ArrayList<>(704);
    static Dt3Machine forge;
    static EnergyHatchPartMachine power;
    static MESuperPatternBufferPartMachine feed;
    static DriveBlockEntity drive;

    private static final IdentityHashMap<TraceabilityPredicate, BlockState> palette = new IdentityHashMap<>();
    private static BlockPatternAccessor pattern;
    private static int chunk, row, placed, formationTicks, waitTicks;
    private static boolean ready;

    static boolean tick(ServerPlayer player) {
        if (ready) return true;
        var level = player.serverLevel();
        if (pattern == null) {
            var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(Dt3Pattern.ID);
            var active = def.getPatternFactory().get();
            if (!Dt3Pattern.matches(active)) throw new AssertionError("DT-3 pattern not installed");
            pattern = (BlockPatternAccessor) active;
        }
        // North-facing shell spans x=42..214 and z=100..199, beyond low view distances.
        if (chunk < 12 * 7) {
            for (int i = 0; i < 4; i++, chunk++) level.setChunkForced(2 + chunk % 12, 6 + chunk / 12, true);
            return false;
        }
        if (feed == null) {
            if (!build(level)) return false;
            if (coils.size() != 704) throw new AssertionError("DT-3 infinity coils=" + coils.size());
            power = (EnergyHatchPartMachine) place(player, P.west(), GTMachines.ENERGY_INPUT_HATCH[1].defaultBlockState());
            feed = (MESuperPatternBufferPartMachine) place(player, P.east(),
                    GTRegistries.MACHINES.get(new ResourceLocation("gtladditions:me_super_pattern_buffer")).defaultBlockState());
            connect(player);
            return false;
        }
        if (forge == null) {
            forge = (Dt3Machine) place(player, P, GTRegistries.MACHINES.get(Dt3Pattern.ID).defaultBlockState());
            return false;
        }
        if (!forge.isFormed()) {
            // Prefer the native async check. A slow worker can fall back to the same locked server path.
            if (++formationTicks < 40) return false;
            var lock = forge.getPatternLock();
            lock.lock();
            try {
                if (!forge.isFormed()) {
                    if (!forge.checkPattern()) {
                        var state = forge.getMultiblockState();
                        throw new AssertionError("DT-3 mismatch at " + state.getPos() + " " + state.error);
                    }
                    forge.setFlipped(forge.getMultiblockState().isNeededFlip());
                    forge.onStructureFormed();
                    var saved = MultiblockWorldSavedData.getOrCreate(level);
                    saved.addMapping(forge.getMultiblockState());
                    saved.removeAsyncLogic(forge);
                }
            } finally {
                lock.unlock();
            }
        }
        if (!forge.isFormed() || !forge.portsBound() || forge.centralHeat() != 36000
                || !forge.getParts().contains(feed) || !forge.getParts().contains(power))
            throw new AssertionError("DT-3 heat=" + forge.centralHeat() + " parts=" + forge.getParts());
        var node = feed.getMainNode();
        var storage = drive.getMainNode();
        if (++waitTicks > 120) throw new AssertionError("DT-3 AE feed=" + node.isActive() + " drive=" + storage.isActive());
        if (waitTicks < 10 || !node.isActive() || !storage.isActive() || node.getGrid() != storage.getGrid()) return false;
        power.energyContainer.changeEnergy(power.energyContainer.getEnergyCapacity());
        ready = true;
        return true;
    }

    private static boolean build(ServerLevel level) {
        var cells = pattern.gtlEnhancedcore$getBlockMatches();
        var center = pattern.enhanced$getCenterOffset();
        int height = cells[0].length;
        var infinity = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("kubejs:infinity_coil_block"));
        int limit = placed + 4096;
        while (row < cells.length * height && placed < limit) {
            int z = row / height, y = row % height;
            row++;
            for (int x = 0; x < cells[z][y].length; x++) {
                var rule = cells[z][y][x];
                if (rule.isAny()) continue;
                var pos = P.offset(pattern.enhanced$chamberOffset(x - center[0], y - center[1], z - center[4],
                        Direction.NORTH, Direction.NORTH, false));
                if (pos.equals(P) || pos.equals(P.west()) || pos.equals(P.east())) continue;
                // Port predicates list casing first. Z lists the 36000 K infinity coil first.
                var state = palette.computeIfAbsent(rule, r -> Stream.concat(r.common.stream(), r.limited.stream())
                        .filter(s -> s.candidates != null).flatMap(s -> java.util.Arrays.stream(s.candidates.get()))
                        .findFirst().orElseThrow().getBlockState());
                if (!level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE))
                    throw new AssertionError("DT-3 placement " + pos + " " + state);
                if (state.is(infinity)) coils.add(pos);
                placed++;
            }
        }
        return row == cells.length * height;
    }

    static MetaMachine place(ServerPlayer player, BlockPos pos, BlockState state) {
        var level = player.serverLevel();
        level.setBlockAndUpdate(pos, state);
        var machine = MetaMachine.getMachine(level, pos);
        if (machine instanceof IMachineLife life) life.onMachinePlaced(player, ItemStack.EMPTY);
        machine.setFrontFacing(Direction.NORTH);
        return machine;
    }

    private static Item item(String name) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation("ae2", name));
    }

    private static void connect(ServerPlayer player) {
        var level = player.serverLevel();
        var cable = P.east().north();
        level.setBlockAndUpdate(cable.east(), ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation("ae2:creative_energy_cell")).defaultBlockState());
        level.setBlockAndUpdate(cable.above(), ForgeRegistries.BLOCKS.getValue(new ResourceLocation("ae2:drive")).defaultBlockState());
        drive = (DriveBlockEntity) level.getBlockEntity(cable.above());
        drive.getInternalInventory().setItemDirect(0, item("item_storage_cell_256k").getDefaultInstance());
        drive.getInternalInventory().setItemDirect(1, item("fluid_storage_cell_256k").getDefaultInstance());
        PartHelper.setPart(level, cable, null, player, (IPartItem<?>) item("fluix_glass_cable"));
    }
}

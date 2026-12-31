package com.gtl.enhancedcore.audit;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.blockentity.storage.DriveBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEIOPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** A powered, sleeping grid per fixture. The normal drive starts empty, the super hatch has a one-call cap. */
final class DualCoreGridChecks {
    private static final Map<AEItemKey, Long> INPUT = Map.of(AEItemKey.of(Items.IRON_INGOT), 17L,
            AEItemKey.of(Items.GOLD_INGOT), 19L, AEItemKey.of(Items.EMERALD), 23L);
    private final MEPatternBufferPartMachine machine;
    private final DriveBlockEntity drive;
    private final String name;
    private boolean started;

    DualCoreGridChecks(ServerPlayer player, BlockPos where, String machineId) {
        name = machineId;
        var level = player.serverLevel();
        var block = GTRegistries.MACHINES.get(new ResourceLocation(machineId));
        level.setBlockAndUpdate(where, block.defaultBlockState());
        var placed = MetaMachine.getMachine(level, where);
        if (placed instanceof IMachineLife life) life.onMachinePlaced(player, ItemStack.EMPTY);
        machine = (MEPatternBufferPartMachine) placed;
        machine.setFrontFacing(Direction.NORTH);
        var cable = where.north();
        level.setBlockAndUpdate(cable.east(), ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation("ae2:creative_energy_cell")).defaultBlockState());
        level.setBlockAndUpdate(cable.above(), ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation("ae2:drive")).defaultBlockState());
        drive = (DriveBlockEntity) level.getBlockEntity(cable.above());
        if (machine instanceof MESuperPatternBufferPartMachine wide) {
            wide.setOutputTransferLimit(1);
            supplyCell();
        }
        PartHelper.setPart(level, cable, null, player, (IPartItem<?>) item("fluix_glass_cable"));
    }

    private static Item item(String name) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation("ae2", name));
    }

    private void supplyCell() {
        drive.getInternalInventory().setItemDirect(0, item("item_storage_cell_256k").getDefaultInstance());
    }

    private void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(name + " " + what);
    }

    private boolean sleeping() throws Exception {
        var flag = MEIOPartMachine.class.getDeclaredField("isSleeping");
        flag.setAccessible(true);
        return flag.getBoolean(machine);
    }

    void begin() throws Exception {
        require(machine.getMainNode().isActive(), "grid inactive");
        require(sleeping(), "empty ticker did not sleep");
        var inventory = machine.getTerminalPatternInventory();
        inventory.setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1L)},
                new GenericStack[]{new GenericStack(AEItemKey.of(Items.IRON_NUGGET), 9L)}));
        var slots = (Object[]) machine.getInternalInventory();
        var add = slots.getClass().getComponentType().getMethod("add", AEKey.class, long.class);
        for (var e : INPUT.entrySet()) add.invoke(slots[0], e.getKey(), e.getValue().longValue());
        if (machine instanceof MESuperPatternBufferPartMachine wide) {
            inventory.setItemDirect(0, ItemStack.EMPTY);
            require(wide.widePending().size() == 2, "single-operation transfer cap");
        } else {
            DualCoreRefundChecks.refund(machine, DualCoreRefundChecks.serverClick());
            require(machine.getBuffer().size() == 3, "unexpected capacity without cell");
        }
        require(!sleeping(), "manual refund failed to wake the ticker");
        started = true;
    }

    void unblock() {
        if (started && !(machine instanceof MESuperPatternBufferPartMachine)) {
            require(machine.getBuffer().size() == 3, "offline loss");
            supplyCell();
        }
    }

    long delivered() {
        require(started && machine.getMainNode().isActive(), "no active test network");
        var stock = machine.getMainNode().getGrid().getStorageService().getInventory().getAvailableStacks();
        require(!PatternBufferAccess.hasPendingOutputs(machine), "did not retry");
        long total = 0;
        for (var e : INPUT.entrySet()) {
            long actual = stock.get(e.getKey());
            require(actual == e.getValue(), "expected " + e + " received " + actual);
            total += actual;
        }
        return total;
    }
}

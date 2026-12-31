package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.blockentity.storage.DriveBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperExtendedOutputPartMachine;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEExtendedOutputPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEIOPartMachine;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;
import org.gtlcore.gtlcore.utils.datastructure.Int128;

/** Real cable tree, drives and GTL hatches. The load driver supplies finished goods at the output queue. */
final class LateGameGrid {
    static final int PORTS = LateGameLoad.LARGE ? 1024 : 512, SOURCES = LateGameLoad.LARGE ? 64 : 32;
    static final int TYPES = LateGameLoad.LARGE ? 7168 : 1536, LIQUIDS = LateGameLoad.LARGE ? 384 : 192;
    static final int QUERIES = LateGameLoad.LARGE ? 8 : 4;
    private static final int WIDTH = LateGameLoad.LARGE ? 64 : 32;
    static final int OBSTRUCTION_BATCHES = PORTS / WIDTH;
    static final int ROWS = (PORTS + SOURCES) / WIDTH;
    private static final String NORMAL = "gtceu:me_final_pattern_buffer", SUPER = "gtladditions:me_super_pattern_buffer";
    private static final String OUT = "gtceu:me_extended_export_buffer", WIDE_OUT = "gtladditions:me_super_extended_export_buffer";
    private static final BlockPos POWER = new BlockPos(-WIDTH / 2 - 2, 12, -24);

    private final ServerPlayer player;
    private final MEExtendedOutputPartMachine[] ports = new MEExtendedOutputPartMachine[PORTS];
    private final MEPatternBufferPartMachine[] providers = new MEPatternBufferPartMachine[SOURCES];
    private final Runnable[] search = new Runnable[SOURCES];
    private final DriveBlockEntity[] drives = new DriveBlockEntity[8];
    private final AEItemKey[] goods = new AEItemKey[PORTS];
    private final AEFluidKey[] fluids = new AEFluidKey[LIQUIDS];
    private final long[] expected = new long[PORTS], fluidExpected = new long[LIQUIDS];
    private final int[] slots = {1, 32, 72, 1800, 8, 512, 64, 1800};
    private long calls, rawSlots;

    LateGameGrid(ServerPlayer player) {
        this.player = player;
        for (int i = 0; i < PORTS; i++) goods[i] = AEItemKey.of(Items.GOLD_INGOT, tag(i));
        for (int i = 0; i < LIQUIDS; i++) fluids[i] = AEFluidKey.of(Fluids.WATER, tag(i));
    }

    private static CompoundTag tag(int id) {
        var nbt = new CompoundTag();
        nbt.putInt("lateGameKey", id);
        return nbt;
    }

    static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    IGridNode anchor() {
        return GridHelper.getExposedNode(player.serverLevel(), POWER, Direction.UP);
    }

    private void cable(BlockPos pos) {
        var wire = (IPartItem<?>) ForgeRegistries.ITEMS.getValue(new ResourceLocation("ae2:fluix_glass_cable"));
        PartHelper.setPart(player.serverLevel(), pos, null, player, wire);
    }

    private MEIOPartMachine place(String id, BlockPos pos) {
        var level = player.serverLevel();
        var def = GTRegistries.MACHINES.get(new ResourceLocation(id));
        level.setBlockAndUpdate(pos, def.defaultBlockState());
        var placed = MetaMachine.getMachine(level, pos);
        if (placed instanceof IMachineLife life) life.onMachinePlaced(player, ItemStack.EMPTY);
        var hatch = (MEIOPartMachine) placed;
        hatch.setFrontFacing(Direction.NORTH);
        hatch.getMainNode().setOwningPlayer(player);
        return hatch;
    }

    void build(int row) {
        var level = player.serverLevel();
        if (row == 0) {
            level.setBlockAndUpdate(POWER, ForgeRegistries.BLOCKS.getValue(
                    new ResourceLocation("ae2:creative_energy_cell")).defaultBlockState());
            for (int j = 0; j < drives.length; j++) {
                var p = POWER.south(2 + 2 * j);
                level.setBlockAndUpdate(p, ForgeRegistries.BLOCKS.getValue(new ResourceLocation("ae2:drive")).defaultBlockState());
                drives[j] = (DriveBlockEntity) level.getBlockEntity(p);
                drives[j].getMainNode().setOwningPlayer(player);
                if (j < 4) fill(drives[j], "item");
            }
            cable(POWER.east());
        }
        var pivot = POWER.east().south(row * 3);
        if (row > 0) for (int i = 2; i >= 0; i--) cable(pivot.north(i));
        for (int x = 0; x < WIDTH; x++) {
            var here = pivot.east(x + 1);
            int i = row * WIDTH + x;
            if (i < PORTS) {
                var port = (MEExtendedOutputPartMachine) place(i % 2 == 0 ? OUT : WIDE_OUT, here.south());
                if (port instanceof MESuperExtendedOutputPartMachine wide) wide.setOutputTransferLimit(64);
                ports[i] = port;
            } else {
                providers[i - PORTS] = (MEPatternBufferPartMachine) place(i % 2 == 0 ? NORMAL : SUPER, here.south());
            }
            cable(here);
        }
    }

    private static void fill(DriveBlockEntity drive, String type) {
        var disk = ForgeRegistries.ITEMS.getValue(new ResourceLocation("ae2", type + "_storage_cell_256k"));
        require(disk != null && disk != Items.AIR, type + " disk missing");
        for (int i = 0; i < 10; i++) drive.getInternalInventory().setItemDirect(i, disk.getDefaultInstance());
    }

    Map<String,Object> standalone() throws Exception {
        var pos = POWER.west(4);
        var normal = (MEPatternBufferPartMachine) place(NORMAL, pos);
        var wide = (MESuperPatternBufferPartMachine) place(SUPER, pos.west(2));
        var result = new LinkedHashMap<>(LateGameRecipeCheck.run(normal, wide, player));
        result.put("estimates", LateGameContracts.estimates());
        result.put("envelopes", LateGameContracts.payloads());
        result.put("cellTypes", LateGameContracts.cells(player));
        result.put("normalTanks", LateGameContracts.tanks(normal));
        result.put("superTanks", LateGameContracts.tanks(wide));
        result.put("normalRefundBuffer", normal.getBuffer().getClass().getName());
        result.put("recipeTables", LateGameContracts.recipes(player));
        return result;
    }

    int online(IGrid grid) {
        int n = 0;
        for (var machine : ports) if (machine.getMainNode().isActive() && machine.getMainNode().getGrid() == grid) n++;
        for (var machine : providers) if (machine.getMainNode().isActive() && machine.getMainNode().getGrid() == grid) n++;
        for (var drive : drives) if (drive.getMainNode().isActive() && drive.getMainNode().getGrid() == grid) n++;
        return n;
    }

    int expectedOnline() { return ports.length + providers.length + drives.length; }

    void install(int index) throws Exception {
        search[index] = LateGameRecipeCheck.load(providers[index], slots[index % slots.length], player);
    }

    void seed(IGrid grid) {
        var inv = grid.getStorageService().getInventory();
        var action = IActionSource.ofPlayer(player);
        for (int i = 0; i < TYPES; i++) {
            var key = AEItemKey.of(Items.PAPER, tag(i));
            require(inv.insert(key, i + 1L, Actionable.MODULATE, action) == i + 1L, "preload " + i);
        }
        for (int i = 0; i < PORTS; i++) {
            require(inv.insert(goods[i], 1L, Actionable.MODULATE, action) == 1L, "output key " + i);
            expected[i] = 1;
        }
        require(inv.insert(fluids[0], 1L, Actionable.SIMULATE, action) == 0L, "unexpected fluid storage");
    }

    void lookup(int tick) {
        int offset = tick * QUERIES % SOURCES;
        for (int i = offset; i < offset + QUERIES; i++) {
            search[i].run();
            rawSlots += slots[i % slots.length];
            calls++;
        }
    }

    void supply(int tick) {
        int start = (tick % 8) * (PORTS / 8);
        for (int i = start; i < start + PORTS / 8; i++) {
            long quantity = 5 + i % 11;
            var machine = ports[i];
            if (machine instanceof MESuperExtendedOutputPartMachine wide) {
                var stock = wide.widePending().get(goods[i]);
                if (stock == null) wide.widePending().put(goods[i], new Int128(quantity));
                else stock.add(quantity);
            } else machine.getBuffer().addTo(goods[i], quantity);
            expected[i] += quantity;
            machine.getMETrait().notifySelfIO();
        }
    }

    void obstruct(int batch) {
        for (int i = batch * WIDTH; i < (batch + 1) * WIDTH; i++) {
            var machine = ports[i];
            for (int j = 0; j < LIQUIDS; j++) {
                long amount = 125 + i % 7 + j % 13;
                if (machine instanceof MESuperExtendedOutputPartMachine wide)
                    wide.widePending().put(fluids[j], new Int128(amount));
                else machine.getBuffer().put(fluids[j], amount);
                fluidExpected[j] += amount;
            }
            machine.getMETrait().notifySelfIO();
        }
    }

    void restore() {
        for (int j = 4; j < drives.length; j++) fill(drives[j], "fluid");
    }

    /** Each loopback port receives exactly one item key. Any other entry is stalled tagged water. */
    int pendingLiquids() {
        int count = 0;
        for (int i = 0; i < PORTS; i++) {
            if (ports[i] instanceof MESuperExtendedOutputPartMachine wide) {
                var backlog = wide.widePending();
                count += backlog.size() - (backlog.containsKey(goods[i]) ? 1 : 0);
            } else {
                var backlog = ports[i].getBuffer();
                count += backlog.size() - (backlog.containsKey(goods[i]) ? 1 : 0);
            }
        }
        return count;
    }

    int waiting() {
        int waiting = 0;
        for (var hatch : ports) {
            waiting += hatch instanceof MESuperExtendedOutputPartMachine wide ? wide.widePending().size() : hatch.getBuffer().size();
        }
        return waiting;
    }

    Map<String, Object> account(IGrid grid, boolean obstructed) {
        var list = grid.getStorageService().getInventory().getAvailableStacks();
        long coreReceived = 0, addReceived = 0, coreLeft = 0, addLeft = 0;
        for (int i = 0; i < PORTS; i++) {
            long actual = list.get(goods[i]), left;
            var hatch = ports[i];
            if (hatch instanceof MESuperExtendedOutputPartMachine wide) {
                var qty = wide.widePending().get(goods[i]);
                left = qty == null ? 0L : qty.longValueExact();
                addReceived += actual - 1;
                addLeft += left;
            } else {
                left = hatch.getBuffer().getLong(goods[i]);
                coreReceived += actual - 1;
                coreLeft += left;
            }
            require(actual + left == expected[i], "item " + i + " received " + actual + ", pending " + left + ", sent " + expected[i]);
        }
        long liquidReceived = 0, liquidLeft = 0;
        for (int j = 0; j < LIQUIDS; j++) {
            long actual = list.get(fluids[j]);
            long remainder = 0;
            if (obstructed) {
                for (var hatch : ports) {
                    if (hatch instanceof MESuperExtendedOutputPartMachine wide) {
                        var qty = wide.widePending().get(fluids[j]);
                        if (qty != null) remainder += qty.longValueExact();
                    } else remainder += hatch.getBuffer().getLong(fluids[j]);
                }
                require(actual == 0 && remainder > 0, "fluid accepted before disks " + j);
            }
            require(actual + remainder == fluidExpected[j], "fluid " + j + " received " + actual + ", pending " + remainder + ", sent " + fluidExpected[j]);
            liquidReceived += actual;
            liquidLeft += remainder;
        }
        for (int i = 0; i < TYPES; i++) require(list.get(AEItemKey.of(Items.PAPER, tag(i))) == i + 1L, "altered background key " + i);
        var result = new LinkedHashMap<String, Object>();
        result.put("coreItemReceipts", coreReceived);
        result.put("addItemReceipts", addReceived);
        result.put("coreItemPending", coreLeft);
        result.put("addItemPending", addLeft);
        result.put("fluidReceiptsMb", liquidReceived);
        result.put("fluidPendingMb", liquidLeft);
        result.put("pendingEntries", waiting());
        result.put("lookupCalls", calls);
        result.put("activeSlotsRead", rawSlots);
        return result;
    }
}

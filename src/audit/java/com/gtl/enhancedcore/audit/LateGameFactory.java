package com.gtl.enhancedcore.audit;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import com.gregtechceu.gtceu.api.block.ActiveBlock;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.block.Blocks;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferMethods;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import com.gtl.enhancedcore.mixin.gtceu.StructureSearchFormationInvoker;
import com.gtladd.gtladditions.common.machine.multiblock.part.MESuperPatternBufferPartMachine;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.integration.ae2.pattern.PatternQuickUploadMetadata;

/** Fresh flat world only. Real IV orders and physical hatch debits, without unattended stock control. */
final class LateGameFactory {
    private static final ResourceLocation RECIPE = new ResourceLocation("gtceu:forge_hammer/hammer_creon_rod_to_long_rod");
    private static final int PER_FLOOR = 12;
    private record Cell(int x, int y, int z, BlockState state) {}

    private static final class Line {
        final WorkableElectricMultiblockMachine host;
        final MESuperPatternBufferPartMachine feed;
        IPatternDetails pattern;
        IvJob job;
        long lastEU, spent, billed, delivered;

        Line(WorkableElectricMultiblockMachine host, MESuperPatternBufferPartMachine feed) {
            this.host = host;
            this.feed = feed;
        }

        /** Refilling after sampling keeps test power independent of machine processing. */
        long replenish() {
            var power = host.getEnergyContainer();
            long now = power.getEnergyStored();
            long debit = lastEU - now;
            long missing = power.getEnergyCapacity() - now;
            if (missing > 0) power.changeEnergy(missing);
            lastEU = power.getEnergyStored();
            return debit;
        }
    }

    private final ServerPlayer player;
    private final IActionSource source;
    private final AEItemKey raw = item("gtladditions:creon_rod");
    private final AEItemKey product = item("gtladditions:long_creon_rod");
    private final Line[] lines;
    private final List<Cell> layout = new ArrayList<>();
    private final int columns, dx, dy, dz;
    private long initialRaw, initialProduct, supplied, submitted, refunded, paidMachineTicks;
    private int peakPaying, peakActive, ticks, offerTicks;
    private boolean primed;

    LateGameFactory(ServerPlayer player, int count) {
        require(count > 0 && count <= 12 * PER_FLOOR, "Invalid factory size");
        this.player = player;
        source = IActionSource.ofPlayer(player);
        lines = new Line[count];
        var def = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(
                new ResourceLocation("gtl_enhancedcore:plasma_machine_tool"));
        var shape = def.getMatchingShapes().getFirst().getBlocks();
        int w = shape.length, h = shape[0].length, d = shape[0][0].length;
        columns = w <= 20 ? 4 : 3;
        int rows = PER_FLOOR / columns;
        dx = 88 / columns;
        dy = 24;
        dz = 110 / rows;
        require(w + 2 <= dx && h + 2 <= dy && d + 2 <= dz, "Unexpected shape " + w + "x" + h + "x" + d);
        BlockPos center = null;
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) {
            var info = shape[x][y][z];
            if (info != null && info.getBlockState().is(def.getBlock())) center = new BlockPos(x, y, z);
        }
        require(center != null, "Missing plasma machine controller");
        var casing = block("gtceu:robust_machine_casing");
        var parts = Map.of(center.east(2), block("gtladditions:me_super_pattern_buffer"),
                center.west(), block("gtceu:iv_energy_input_hatch"),
                center.west(2), block("gtceu:auto_maintenance_hatch"),
                center.below(), block("gtceu:iv_parallel_hatch"));
        Cell controller = null;
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) for (int z = 0; z < d; z++) {
            var info = shape[x][y][z];
            if (info == null || info.getBlockState().isAir()) continue;
            var pos = new BlockPos(x, y, z);
            var state = info.getBlockState();
            if (pos.equals(center)) {
                controller = new Cell(x, y, z, state);
                continue;
            }
            if (z == center.getZ() && Math.abs(x - center.getX()) <= 3 && Math.abs(y - center.getY()) <= 2)
                state = parts.getOrDefault(pos, casing);
            layout.add(new Cell(x, y, z, state));
        }
        // Build the controller last, after the real hatches are present.
        layout.add(controller);
    }

    private static BlockState block(String id) {
        var block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        require(block != null && !block.defaultBlockState().isAir(), "Missing " + id);
        return block.defaultBlockState();
    }

    private static AEItemKey item(String id) {
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
        require(item != null && !item.getDefaultInstance().isEmpty(), "Missing " + id);
        return AEItemKey.of(item);
    }

    void build(int index) {
        require(lines[index] == null, "Duplicate machine " + index);
        var level = player.serverLevel();
        int slot = index % PER_FLOOR;
        var origin = new BlockPos(-43 + slot % columns * dx, (LateGameLoad.LARGE ? 24 : 36) + index / PER_FLOOR * dy, -54 + slot / columns * dz);
        WorkableElectricMultiblockMachine host = null;
        MESuperPatternBufferPartMachine feed = null;
        for (var cell : layout) {
            var pos = origin.offset(cell.x, cell.y, cell.z);
            if (!level.isEmptyBlock(pos)) throw new AssertionError("Factory overlap " + pos);
            level.setBlock(pos, cell.state, 2 | 16);
            if (!(cell.state.getBlock() instanceof IMachineBlock)) continue;
            var part = MetaMachine.getMachine(level, pos);
            if (part instanceof IMachineLife life) life.onMachinePlaced(player, ItemStack.EMPTY);
            if (part instanceof WorkableElectricMultiblockMachine machine) host = machine;
            if (part instanceof MESuperPatternBufferPartMachine buffer) feed = buffer;
        }
        require(host != null && feed != null, "Missing controller or hatch " + index);
        feed.getMainNode().setOwningPlayer(player);
        feed.setFrontFacing(host.getFrontFacing());
        var lock = host.getPatternLock();
        lock.lock();
        try {
            if (!host.isFormed()) {
                if (!host.checkPattern()) {
                    var error = host.getMultiblockState().error;
                    throw new AssertionError("Machine " + index + " pattern failed " +
                            (error == null ? host.getPos() : error.getPos() + " " + error.getErrorInfo().getString()));
                }
                var commit = (StructureSearchFormationInvoker) (Object) host;
                require(commit.enhancedcore$updateStructure(level, false, "factory-audit"), "Cannot form " + index);
            }
            require(host.isFormed() && host.getParts().contains(feed), "Inactive hatch " + index);
        } finally {
            lock.unlock();
        }
        lines[index] = new Line(host, feed);
    }

    void connect(IGridNode anchor) {
        for (var line : lines) if (line != null) {
            var node = line.feed.getMainNode().getNode();
            if (node != null && node.getGrid() != anchor.getGrid()) GridHelper.createConnection(anchor, node);
        }
    }

    int formed() {
        int n = 0;
        for (var line : lines) if (line != null && line.host.isFormed()) n++;
        return n;
    }

    int online(IGrid grid) {
        int n = 0;
        for (var line : lines) if (line != null) {
            var node = line.feed.getMainNode().getNode();
            if (node != null && node.isActive() && node.getGrid() == grid) n++;
        }
        return n;
    }

    int pending() {
        int n = 0;
        for (var line : lines) if (line != null && line.job != null) n++;
        return n;
    }

    void prime(IGrid grid) {
        require(!primed && formed() == lines.length && online(grid) == lines.length, "Factory not ready");
        var recipe = IvBuffers.recipes(player.serverLevel(), GTRecipeTypes.FORGE_HAMMER_RECIPES).stream()
                .filter(r -> r.id.equals(RECIPE)).findFirst().orElseThrow(() -> new AssertionError("Missing " + RECIPE));
        require(recipe.duration == 400 && RecipeHelper.getInputEUt(recipe) == 16, "Creon recipe changed");
        ItemStack pattern = PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{new GenericStack(raw, 2)}, new GenericStack[]{new GenericStack(product, 1)});
        PatternQuickUploadMetadata.writeRecipeTypeId(pattern, recipe.recipeType.registryName);
        for (var line : lines) {
            var feed = line.feed;
            require(IvBuffers.bind(feed, line.host) && IvBuffers.jobs(feed).isEmpty(), "IV binding " + feed.getPos());
            feed.getPatternInventory().setStackInSlot(0, pattern.copy());
            var installed = feed.getPatternInventory().getStackInSlot(0);
            line.pattern = ((IvBufferMethods) (Object) feed).iv$realPattern(0, installed);
            require(line.pattern != null && line.pattern.getDefinition().getTag() != null
                    && line.pattern.getDefinition().getTag().contains(IvBuffers.ROUTE_KEY), "No IV route " + feed.getPos());
            line.replenish();
            require(line.lastEU > 0, "Empty power hatch " + feed.getPos());
            line.host.setWorkingEnabled(true);
        }
        var storage = grid.getStorageService().getInventory();
        initialRaw = storage.extract(raw, Long.MAX_VALUE, Actionable.SIMULATE, source);
        initialProduct = storage.extract(product, Long.MAX_VALUE, Actionable.SIMULATE, source);
        supplied = lines.length * 512L;
        require(storage.insert(raw, supplied, Actionable.MODULATE, source) == supplied, "Insufficient drive capacity");
        primed = true;
    }

    private void dispatch(Line line, MEStorage storage) {
        var jobs = IvBuffers.jobs(line.feed);
        var input = new KeyCounter();
        input.add(raw, 2);
        long taken = storage.extract(raw, 2, Actionable.MODULATE, source);
        try {
            require(taken == 2, "Short creon stock");
            if (!line.feed.pushPattern(line.pattern, new KeyCounter[]{input}))
                throw new AssertionError("IV rejected at " + line.feed.getPos() + " " + IvBuffers.state(line.feed).message);
        } finally {
            // A committed job owns its inputs even if a later notification fails.
            if (taken > 0 && jobs.isEmpty()) {
                long back = storage.insert(raw, taken, Actionable.MODULATE, source);
                refunded += back;
                require(back == taken, "ME refused rollback");
            }
        }
        require(jobs.size() == 1, "Expected one IV job");
        var job = jobs.getFirst();
        require(job.slot == 0 && job.totalOperations == 1 && job.recipe.id.equals(RECIPE)
                && job.inventory.size() == 1 && job.inventory.getOrDefault(raw, 0L) == 2L, "Wrong IV job");
        line.job = job;
        submitted++;
    }

    void tick(IGrid grid, boolean offer) {
        require(primed, "Factory not primed");
        var storage = grid.getStorageService().getInventory();
        int paying = 0, running = 0;
        for (var line : lines) {
            var node = line.feed.getMainNode().getNode();
            if (!line.host.isFormed() || node == null || !node.isActive() || node.getGrid() != grid)
                throw new AssertionError("Disconnected machine " + line.host.getPos());
            long debit = line.replenish();
            require(debit >= 0 && (debit == 0 || line.job != null), "Unexpected energy flow");
            if (debit > 0) paying++;
            line.spent += debit;
            var jobs = IvBuffers.jobs(line.feed);
            if (!jobs.isEmpty()) {
                require(jobs.size() == 1 && jobs.getFirst() == line.job, "Untracked IV order");
                if (line.job.active()) running++;
                if (line.job.halted) throw new AssertionError("Halted " + line.host.getPos() + " " + line.job.error);
                continue;
            }
            if (line.job != null) {
                var job = line.job;
                require(job.done() && !job.cancelled && job.completedOperations == 1 && job.deliveredOperations == 1,
                        "Retired without delivery");
                line.billed += job.energyTotal.longValueExact();
                line.delivered++;
                require(line.spent == line.billed && line.spent > 0, "Energy ledger mismatch");
                line.job = null;
            }
            if (offer) dispatch(line, storage);
        }
        ticks++;
        if (offer) offerTicks++;
        peakPaying = Math.max(peakPaying, paying);
        peakActive = Math.max(peakActive, running);
        paidMachineTicks += paying;
    }

    private BlockPos repairPos;
    private BlockState beforeBreak;
    private int repairAge, invalidated = -1, lights;

    /** Run outside the sample. Break one actual lamp in the lowest of the vertically stacked machines. */
    void beginRepair() {
        var level = player.serverLevel();
        var state = lines[0].host.getMultiblockState();
        LongSet active = state.getMatchContext().get("vaBlocks");
        require(active != null && !active.isEmpty(), "Factory has no active casings");
        lights = active.size();
        for (var it = active.iterator(); it.hasNext();) {
            var p = BlockPos.of(it.nextLong());
            var original = level.getBlockState(p);
            if (!(original.getBlock() instanceof ActiveBlock lamp) || !state.isPosInCache(p)
                    || original.hasBlockEntity()) continue;
            BlockState alternate = lamp.changeActive(original, true);
            if (original == alternate) alternate = lamp.changeActive(original, false);
            if (alternate == original || alternate.getBlock() != original.getBlock()) continue;
            require(level.setBlock(p, alternate, 2 | 16) && level.setBlock(p, original, 2 | 16), "Cannot toggle lamp");
            require(formed() == lines.length, "Lamp invalidated a formed structure");
            repairPos = p;
            beforeBreak = original;
            require(level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16), "Could not open test casing");
            return;
        }
        throw new AssertionError("No mutable active casing");
    }

    Map<String, Object> repairTick(IGrid grid) {
        var level = player.serverLevel();
        repairAge++;
        for (int i = 1; i < lines.length; i++) require(lines[i].host.isFormed(), "Other structure invalidated: " + i);
        if (invalidated < 0) {
            if (lines[0].host.isFormed()) {
                require(repairAge < 200, "Missing casing did not invalidate");
                return null;
            }
            invalidated = repairAge;
            require(level.setBlock(repairPos, beforeBreak, 2 | 16), "Could not replace lamp");
        }
        require(repairAge < 650, "Repaired structure did not reform automatically");
        if (repairAge <= invalidated + 20 || formed() != lines.length || online(grid) != lines.length) return null;
        require(lines[0].host.getParts().contains(lines[0].feed) && lines[0].host.getMultiblockState().isPosInCache(repairPos),
                "Repaired machine lost shell or IV hatch");
        return Map.of("activeBlocks", lights, "affected", 1, "unaffected", lines.length - 1, "indexAfter", verifyIndex(),
                "invalidatedByTick", invalidated, "reformedAndConnectedByTick", repairAge,
                "formed", formed(), "online", online(grid), "automatic", true);
    }

    /** Verify both directions against real positions, including all floors of each shared chunk. */
    private Map<String, Integer> verifyIndex() {
        var world = com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData.getOrCreate(player.serverLevel());
        int pairs = 0, snapshots = 0, layers = 0;
        var touched = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (var line : lines) {
            var state = line.host.getMultiblockState();
            require(world.mapping.get(state.controllerPos) == state, "Missing controller " + state.controllerPos);
            var chunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
            for (var it = state.cache.iterator(); it.hasNext();) {
                long pos = it.nextLong();
                chunks.add(net.minecraft.world.level.ChunkPos.asLong(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4));
            }
            for (var it = chunks.iterator(); it.hasNext();) {
                long key = it.nextLong();
                var members = world.chunkPosMapping.get(new net.minecraft.world.level.ChunkPos(key));
                require(members != null && members.contains(state), "Missing chunk membership " + state.controllerPos);
                if (touched.add(key)) {
                    if (members instanceof java.util.concurrent.CopyOnWriteArraySet<?>) snapshots++;
                    layers = Math.max(layers, members.size());
                }
                pairs++;
            }
            for (var entry : world.chunkPosMapping.entrySet()) {
                if (!chunks.contains(entry.getKey().toLong()))
                    require(!entry.getValue().contains(state), "Stale membership " + state.controllerPos);
            }
        }
        require(layers > 1 && pairs > lines.length, "Not a multi-floor fixture");
        return Map.of("chunks", touched.size(), "snapshots", snapshots, "memberships", pairs, "maxMembers", layers);
    }

    private int verifyHeights() throws Exception {
        Class<?> bounds;
        try { bounds = Class.forName("com.gtl.enhancedcore.common.performance.structure.StructureHeight"); }
        catch (ClassNotFoundException before) { return 0; }
        var outside = bounds.getMethod("outside", it.unimi.dsi.fastutil.longs.LongOpenHashSet.class, int.class);
        int verified = 0;
        for (var line : lines) {
            var state = line.host.getMultiblockState();
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (var it = state.cache.iterator(); it.hasNext();) {
                int y = BlockPos.getY(it.nextLong());
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
            require(low <= high && (boolean) outside.invoke(null, state.cache, low - 1)
                    && (boolean) outside.invoke(null, state.cache, high + 1),
                    "Missing range for formed machine " + line.host.getPos());
            for (int y = low; y <= high; y++) require(!(boolean) outside.invoke(null, state.cache, y), "False exclusion at " + y);
            verified++;
        }
        var isolated = new com.gregtechceu.gtceu.api.pattern.MultiblockState(player.serverLevel(), BlockPos.ZERO);
        // A fresh state has no position table until the first pattern attempt calls clean().
        ((org.gtlcore.gtlcore.mixin.gtm.api.machine.IMultiblockStateInvoker) isolated).cleanState();
        var a = new BlockPos(2, -48, 1);
        isolated.addPosCache(a);
        isolated.addPosCache(a);
        isolated.addPosCache(new BlockPos(2, 42, 1));
        require((boolean) outside.invoke(null, isolated.cache, -49) && !(boolean) outside.invoke(null, isolated.cache, -48)
                && (boolean) outside.invoke(null, isolated.cache, 43), "Duplicate position or negative height");
        isolated.cache.remove(a.asLong());
        isolated.cache.add(new BlockPos(2, 112, 1).asLong());
        require(!(boolean) outside.invoke(null, isolated.cache, 112), "Missed same-size external position change");
        isolated.cache.clear();
        isolated.addPosCache(a);
        require((boolean) outside.invoke(null, isolated.cache, 112)
                && !(boolean) outside.invoke(null, isolated.cache, -48), "Expected reset after clear");
        isolated.cache = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        require(!(boolean) outside.invoke(null, isolated.cache, 43), "Expected fallback on replaced position set");
        return verified;
    }

    Map<String, Object> finish(IGrid grid) throws Exception {
        require(primed && formed() == lines.length && online(grid) == lines.length && pending() == 0, "Undrained factory");
        long delivered = 0, spent = 0, min = Long.MAX_VALUE, max = 0;
        for (var line : lines) {
            require(line.delivered > 0 && line.spent == line.billed && line.spent > 0
                    && IvBuffers.jobs(line.feed).isEmpty(), "Incomplete " + line.host.getPos());
            delivered += line.delivered;
            spent += line.spent;
            min = Math.min(min, line.delivered);
            max = Math.max(max, line.delivered);
        }
        var storage = grid.getStorageService().getInventory();
        long consumed = initialRaw + supplied - storage.extract(raw, Long.MAX_VALUE, Actionable.SIMULATE, source);
        long received = storage.extract(product, Long.MAX_VALUE, Actionable.SIMULATE, source) - initialProduct;
        require(delivered == submitted && consumed == 2 * submitted && received == submitted,
                "Creon ledger " + submitted + " submitted, " + delivered + " delivered, " + consumed + " in, " + received + " out");
        var report = new LinkedHashMap<String, Object>();
        report.put("heightChecks", verifyHeights());
        report.put("indexBefore", verifyIndex());
        report.put("machine", "gtl_enhancedcore:plasma_machine_tool");
        report.put("recipe", RECIPE.toString());
        report.put("formed", formed());
        report.put("online", online(grid));
        report.put("machinesWithDelivery", lines.length);
        report.put("blocksPerMachine", layout.size());
        report.put("offerTicks", offerTicks);
        report.put("drainTicks", ticks - offerTicks);
        report.put("peakActive", peakActive);
        report.put("peakPaying", peakPaying);
        report.put("paidMachineTicks", paidMachineTicks);
        report.put("orders", submitted);
        report.put("delivered", delivered);
        report.put("perMachineRange", List.of(min, max));
        report.put("rodsSupplied", supplied);
        report.put("rodsConsumed", consumed);
        report.put("rodsRefunded", refunded);
        report.put("longRodsReceived", received);
        report.put("hatchDebitEU", spent);
        report.put("pending", pending());
        return report;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

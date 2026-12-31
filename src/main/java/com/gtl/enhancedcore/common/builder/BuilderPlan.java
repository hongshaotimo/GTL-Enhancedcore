package com.gtl.enhancedcore.common.builder;

import appeng.api.stacks.AEItemKey;
import com.gtl.enhancedcore.integration.terminal.LampPlacement;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.stream.Stream;

/** Reads the active GT pattern without calling autoBuild or touching the controller's live match state. */
final class BuilderPlan {
    record Target(BlockPos pos, Component name, boolean formed) {}
    record Entry(BlockPos pos, BlockState state, Item item, TraceabilityPredicate predicate, AEItemKey material) {}
    private record Candidate(BlockState state, Item item, AEItemKey material) {}
    private record Options(List<Candidate> body, boolean manualOnly) {}
    private static final long WORK_NANOS = 5_000_000;

    static final class Radar {
        private final BlockPos origin;
        private final int minX, minZ, width, visits;
        final List<Target> targets = new ArrayList<>();
        private int cursor;

        Radar(BlockPos origin) {
            this.origin = origin;
            minX = (origin.getX() - 50) >> 4;
            minZ = (origin.getZ() - 50) >> 4;
            width = ((origin.getX() + 49) >> 4) - minX + 1;
            visits = width * (((origin.getZ() + 49) >> 4) - minZ + 1);
        }

        boolean tick(ServerLevel level, ServerPlayer player) {
            for (int end = Math.min(visits, cursor + 2); cursor < end; cursor++) {
                var chunk = level.getChunkSource().getChunkNow(minX + cursor % width, minZ + cursor / width);
                if (chunk == null) continue;
                for (var entity : chunk.getBlockEntities().values()) {
                    var pos = entity.getBlockPos();
                    if (!(entity instanceof IMachineBlockEntity holder)
                            || !(holder.getMetaMachine() instanceof MultiblockControllerMachine controller)
                            || !inRange(origin, pos) || !BuilderSupply.allowed(level, player, pos, false)) continue;
                    targets.add(new Target(pos, Component.translatable(controller.getDefinition().getDescriptionId()), controller.isFormed()));
                }
            }
            if (cursor != visits) return false;
            targets.sort(Comparator.comparing(Target::formed).thenComparingDouble(t -> t.pos().distSqr(origin))
                    .thenComparingLong(t -> t.pos().asLong()));
            return true;
        }

        private static boolean inRange(BlockPos a, BlockPos b) {
            int x = b.getX() - a.getX(), y = b.getY() - a.getY(), z = b.getZ() - a.getZ();
            return x >= -50 && x < 50 && y >= -50 && y < 50 && z >= -50 && z < 50;
        }
    }

    private final ServerLevel level;
    final MultiblockControllerMachine controller;
    private final Direction front, up;
    private final boolean flip;
    private final TraceabilityPredicate[][][] slices;
    private final int[] layers;
    private final int width, sliceArea, volume;
    private final BlockPos origin, axisX, axisY, axisZ;
    private Probe match;
    private final Map<SimplePredicate, Options> choices = new IdentityHashMap<>();
    private final Map<TraceabilityPredicate, List<SimplePredicate>> bodyRules = new IdentityHashMap<>();
    private final Map<Integer, Map<SimplePredicate, Integer>> counted = new LinkedHashMap<>();
    private final Map<SimplePredicate, Integer> minima = new IdentityHashMap<>();
    private final Map<Integer, Map<SimplePredicate, Integer>> layerMinima = new LinkedHashMap<>();
    // Compact the linear pattern coordinates in place as holes become accepted placements.
    private final IntArrayList cells = new IntArrayList(), states = new IntArrayList();
    private final List<Candidate> palette = new ArrayList<>();
    private final Map<Candidate, Integer> paletteIds = new LinkedHashMap<>();
    private final Long2ObjectOpenHashMap<IntArrayList> bySection = new Long2ObjectOpenHashMap<>();
    final Map<Item, Integer> required = new LinkedHashMap<>(); // Visual form selection groups ordinary item types.
    final Map<AEItemKey, Integer> materials = new LinkedHashMap<>(); // Actual debits distinguish designed lamp states.
    private long existingState;
    private int x, y, z, scanned, nextHole, conflicts, remaining;
    private TraceabilityPredicate lastPredicate;
    private boolean ignore, solidFootprint;
    private int minX, maxX, minY, maxY, minZ, maxZ;

    BuilderPlan(ServerLevel level, MultiblockControllerMachine controller) {
        this.level = level;
        this.controller = controller;
        var anchor = controller.getPos(); // the planning loop skips the controller itself
        minX = maxX = anchor.getX(); minY = maxY = anchor.getY(); minZ = maxZ = anchor.getZ();
        front = controller.getFrontFacing();
        up = controller.getUpwardsFacing();
        flip = controller.isFlipped();
        var pattern = controller.getPattern();
        var transform = (BlockPatternAccessor) pattern;
        slices = transform.gtlEnhancedcore$getBlockMatches();
        var center = transform.enhanced$getCenterOffset();
        // GT's orientation is an axis transform. Resolve it once rather than rotating every cell.
        origin = transform.enhanced$chamberOffset(-center[0], -center[1], -center[4], front, up, flip)
                .offset(controller.getPos());
        axisX = transform.enhanced$chamberOffset(1, 0, 0, front, up, flip);
        axisY = transform.enhanced$chamberOffset(0, 1, 0, front, up, flip);
        axisZ = transform.enhanced$chamberOffset(0, 0, 1, front, up, flip);
        var expanded = new ArrayList<Integer>();
        for (int i = 0; i < pattern.aisleRepetitions.length; i++) {
            for (int repeat = 0; repeat < pattern.aisleRepetitions[i][0]; repeat++) expanded.add(i);
        }
        layers = expanded.stream().mapToInt(Integer::intValue).toArray();
        width = slices[0][0].length;
        sliceArea = width * slices[0].length;
        volume = sliceArea * layers.length;
        match = new Probe(level, controller.getPos());
    }

    boolean stillCurrent(ServerPlayer player) {
        var pos = controller.getPos();
        return level.isLoaded(pos) && MetaMachine.getMachine(level, pos) == controller
                && front == controller.getFrontFacing() && up == controller.getUpwardsFacing()
                && flip == controller.isFlipped() && BuilderSupply.allowed(level, player, pos, false);
    }

    boolean tick() {
        long deadline = System.nanoTime() + WORK_NANOS;
        int inspected = 0;
        while (z < layers.length) {
            var row = slices[layers[z]][y];
            for (; x < width; x++, scanned++) {
                var predicate = row[x];
                if (predicate != lastPredicate) {
                    lastPredicate = predicate;
                    ignore = predicate.isController || predicate.isAny();
                    solidFootprint = !ignore && !predicate.isAir();
                }
                if (ignore) continue;
                if ((++inspected & 63) == 0 && System.nanoTime() >= deadline) return false;
                inspect(position(x, y, z), predicate);
            }
            x = 0;
            if (++y == slices[layers[z]].length) {
                if (!match.getLayerCount().isEmpty()) {
                    counted.put(z, new IdentityHashMap<>(match.getLayerCount()));
                    match.getLayerCount().clear();
                }
                y = 0;
                z++;
            }
            // Wildcards never query the world and don't consume candidate work.
            if (System.nanoTime() >= deadline) return false;
        }
        // Existing working parts count first, so a missing casing never displaces a real hatch.
        for (; nextHole < cells.size(); nextHole++) {
            if ((nextHole & 63) == 0 && System.nanoTime() >= deadline) return false;
            int cell = cells.getInt(nextHole);
            var pos = position(cell);
            var selected = pick(pos, predicate(cell), cell / sliceArea);
            if (selected == null) { remaining++; continue; }
            int index = size();
            cells.set(index, cell);
            states.add(paletteIds.computeIfAbsent(selected, key -> {
                palette.add(key);
                return palette.size() - 1;
            }));
            bySection.computeIfAbsent(SectionPos.asLong(pos), k -> new IntArrayList()).add(index);
            required.merge(selected.item(), 1, Integer::sum);
            materials.merge(selected.material(), 1, Integer::sum);
        }
        minima.forEach((rule, count) -> {
            if (!options(rule).manualOnly()) remaining += Math.max(0, count - match.getGlobalCount().getOrDefault(rule, 0));
        });
        layerMinima.forEach((layer, rules) -> rules.forEach((rule, count) -> {
            if (!options(rule).manualOnly()) remaining += Math.max(0, count - counted.getOrDefault(layer, Map.of()).getOrDefault(rule, 0));
        }));
        cells.size(size());
        match = null;
        choices.clear();
        bodyRules.clear();
        counted.clear();
        return true;
    }

    int progress() {
        return scanned < volume ? (int) (scanned * 50L / volume)
                : 50 + (int) (nextHole * 49L / Math.max(1, cells.size()));
    }

    // Block faces, not block centers. Includes already placed and manual-only cells, not just deliveries.
    AABB structureBounds() { return new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1); }

    boolean equivalent(BuilderPlan other) {
        return controller==other.controller && front==other.front && up==other.up && flip==other.flip
                && origin.equals(other.origin) && existingState==other.existingState
                && conflicts==other.conflicts && remaining==other.remaining
                && cells.equals(other.cells) && states.equals(other.states) && palette.equals(other.palette)
                && java.util.Arrays.equals(layers,other.layers);
    }
    boolean cleanTarget() { return conflicts==0 && !controller.isFormed(); }
    int size() { return states.size(); }
    int unresolved() { return remaining + conflicts; }

    private BlockPos position(int cell) { return position(cell % width, cell % sliceArea / width, cell / sliceArea); }

    private BlockPos position(int x, int y, int z) {
        return origin.offset(x * axisX.getX() + y * axisY.getX() + z * axisZ.getX(),
                x * axisX.getY() + y * axisY.getY() + z * axisZ.getY(),
                x * axisX.getZ() + y * axisY.getZ() + z * axisZ.getZ());
    }

    private TraceabilityPredicate predicate(int cell) {
        return slices[layers[cell / sliceArea]][cell % sliceArea / width][cell % width];
    }

    // Page encoding needs neither an Entry/predicate nor a BlockPos object per target.
    long packedTarget(int index) {
        int cell = cells.getInt(index), x = cell % width, y = cell % sliceArea / width, z = cell / sliceArea;
        return BlockPos.asLong(origin.getX() + x * axisX.getX() + y * axisY.getX() + z * axisZ.getX(),
                origin.getY() + x * axisX.getY() + y * axisY.getY() + z * axisZ.getY(),
                origin.getZ() + x * axisX.getZ() + y * axisY.getZ() + z * axisZ.getZ());
    }

    int stateId(int index) {
        return net.minecraft.world.level.block.Block.getId(palette.get(states.getInt(index)).state());
    }

    Entry entry(int index) {
        int cell = cells.getInt(index);
        var candidate = palette.get(states.getInt(index));
        return new Entry(position(cell), candidate.state(), candidate.item(), predicate(cell), candidate.material());
    }

    List<BuilderWire.Ghost> ghosts(BlockPos anchor) {
        // Only the nearby slice travels to the previewing player; going near another part refreshes it.
        var order = Comparator.comparingDouble((BuilderWire.Ghost e) -> e.pos().distSqr(anchor));
        var nearest = new PriorityQueue<BuilderWire.Ghost>(order.reversed());
        int sx = anchor.getX() >> 4, sy = anchor.getY() >> 4, sz = anchor.getZ() >> 4;
        for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++) for (int dy = -3; dy <= 3; dy++) {
            var indices = bySection.get(SectionPos.asLong(sx + dx, sy + dy, sz + dz));
            if (indices == null) continue;
            for (int i = 0; i < indices.size(); i++) {
                int index = indices.getInt(i);
                var pos = position(cells.getInt(index));
                double distance = pos.distSqr(anchor);
                if (distance > 48 * 48) continue;
                if (nearest.size() < 384 || distance < nearest.peek().pos().distSqr(anchor)) {
                    if (level.isLoaded(pos) && level.getBlockState(pos).isAir())
                        nearest.add(new BuilderWire.Ghost(pos, palette.get(states.getInt(index)).state()));
                    if (nearest.size() > 384) nearest.remove();
                }
            }
        }
        return nearest.stream().sorted(order).toList();
    }

    private void inspect(BlockPos pos, TraceabilityPredicate predicate) {
        if (solidFootprint) {
            minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
            minY = Math.min(minY, pos.getY()); maxY = Math.max(maxY, pos.getY());
            minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
        }
        for (var rule : predicate.limited) {
            if (rule.minCount > 0) minima.putIfAbsent(rule, rule.minCount);
            if (rule.minLayerCount > 0) layerMinima.computeIfAbsent(z, k -> new IdentityHashMap<>()).putIfAbsent(rule, rule.minLayerCount);
        }
        if (level.isOutsideBuildHeight(pos) || !match.at(pos, predicate)) { conflicts++; return; }
        if (match.getBlockState().isAir()) {
            if (!predicate.hasAir() && !predicate.isAir()) cells.add(scanned);
            return;
        }
        existingState = 31*existingState + 31L*pos.asLong() + net.minecraft.world.level.block.Block.getId(match.getBlockState());
        if (!predicate.test(match)) conflicts++;
    }

    private Candidate pick(BlockPos pos, TraceabilityPredicate predicate, int layer) {
        if (!match.at(pos, predicate) || !match.getBlockState().isAir()) return null;
        // A casing-or-hatch cell can use its casing. A hatch-only cell contributes no material or flight.
        var rules = bodyRules.computeIfAbsent(predicate, key ->
                Stream.concat(key.limited.stream(), key.common.stream())
                        .filter(rule -> !options(rule).body().isEmpty()).toList());
        if (rules.isEmpty()) return null;
        var local = counted.getOrDefault(layer, Map.of());
        var global = match.getGlobalCount();
        for (int priority = 3; priority >= 0; priority--) {
            for (var rule : rules) {
                if (prioritize(rule, local, global) != priority
                        || rule.maxCount >= 0 && global.getOrDefault(rule, 0) >= rule.maxCount
                        || rule.maxLayerCount >= 0 && local.getOrDefault(rule, 0) >= rule.maxLayerCount) continue;
                for (var candidate : options(rule).body()) {
                    if (!match.accepts(rule, candidate.state())) continue;
                    if (rule.minCount >= 0 || rule.maxCount >= 0) global.merge(rule, 1, Integer::sum);
                    if (rule.minLayerCount >= 0 || rule.maxLayerCount >= 0)
                        counted.computeIfAbsent(layer, k -> new IdentityHashMap<>()).merge(rule, 1, Integer::sum);
                    return candidate;
                }
            }
        }
        return null;
    }

    private Options options(SimplePredicate rule) {
        return choices.computeIfAbsent(rule, key -> {
            BlockInfo[] infos = key.candidates == null ? null : key.candidates.get();
            if (infos == null || infos.length == 0) return new Options(List.of(), false);
            var body = new ArrayList<Candidate>();
            boolean manualOnly = true;
            for (var info : infos) {
                var state = info.getBlockState();
                // Includes add-on ports, without guessing from their registry names or constructing hatches.
                if (state.getBlock() instanceof IMachineBlock) continue;
                manualOnly = false;
                if (key.nbtParser != null || state.isAir() || !state.getFluidState().isEmpty()) continue;
                if (info.getItemStackForm().getItem() instanceof BlockItem item && !(item instanceof DoubleHighBlockItem)
                        && item.getBlock() == state.getBlock()) body.add(new Candidate(state, item,
                                state.getBlock() instanceof com.gregtechceu.gtceu.common.block.LampBlock
                                        ? AEItemKey.of(LampPlacement.returnedStack(state)) : AEItemKey.of(item)));
            }
            return new Options(body, manualOnly);
        });
    }

    private static int prioritize(SimplePredicate rule, Map<SimplePredicate, Integer> local, Map<SimplePredicate, Integer> global) {
        if (rule.minLayerCount > local.getOrDefault(rule, 0)) return 3;
        if (rule.minCount > global.getOrDefault(rule, 0)) return 2;
        return rule.minCount < 0 && rule.maxCount < 0 && rule.minLayerCount < 0 && rule.maxLayerCount < 0 ? 1 : 0;
    }

    boolean alreadyFits(Entry entry) {
        var probe = new Probe(level, controller.getPos());
        return probe.at(entry.pos(), entry.predicate()) && entry.predicate().test(probe);
    }

    private static final class Probe extends MultiblockState {
        private BlockState pretend;
        private BlockEntity virtualEntity;
        Probe(ServerLevel level, BlockPos controller) {
            super(level, controller);
            clean();
        }

        boolean at(BlockPos pos, TraceabilityPredicate predicate) { return update(pos, predicate); }

        boolean accepts(SimplePredicate rule, BlockState state) {
            pretend = state;
            try {
                if (state.getBlock() instanceof EntityBlock block && state.hasBlockEntity())
                    virtualEntity = block.newBlockEntity(getPos(), state);
                return rule.predicate.test(this);
            } finally {
                pretend = null;
                virtualEntity = null;
            }
        }

        @Override public BlockState getBlockState() { return pretend == null ? super.getBlockState() : pretend; }
        @Override public BlockEntity getTileEntity() { return pretend == null ? super.getTileEntity() : virtualEntity; }
        @Override public BlockState getOffsetState(Direction direction) {
            var pos = getPos().relative(direction);
            return world.isLoaded(pos) ? world.getBlockState(pos) : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
    }
}

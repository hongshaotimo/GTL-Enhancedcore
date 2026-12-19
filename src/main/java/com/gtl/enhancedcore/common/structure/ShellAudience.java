package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import com.gtl.enhancedcore.common.structure.ShellImage.Shape;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;

import static com.gtl.enhancedcore.common.structure.ShellImage.*;

/** Owned by one ServerLevel through DraconicVolumes. All access runs on its tick thread.
 * A slot has no machine, chunk, player, level, geometry or collision-page references.
 * The index contains a few 8x8 cell entries, not one per occupied block or chunk. */
final class ShellAudience {
    private static final ResourceLocation FORGE = new ResourceLocation("gtceu", "star_ultimate_material_forge_factory");
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final int MAX_DORMANT = 1024;
    private final HashMap<UUID, View> viewers = new HashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<Slot>> grid = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<Slot>> dormantParts = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Slot> active = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectLinkedOpenHashMap<Slot> dormant = new Long2ObjectLinkedOpenHashMap<>();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> dormantChunks = new Long2ObjectOpenHashMap<>();
    private final LongArrayFIFOQueue detaching = new LongArrayFIFOQueue();
    private final LongOpenHashSet forges = new LongOpenHashSet();
    private long tick, topology, revision, nextIdentity;

    private static final class Slot {
        final int owner;
        final Shape shape;
        final ShellFootprint blocks;
        final ShellWatchGrid.Footprint footprint;
        Motion motion;
        long seen;
        boolean retired;

        Slot(int owner, Shape shape, ShellFootprint blocks) {
            this.blocks = blocks;
            this.owner = owner;
            this.shape = shape;
            var b = shape.bounds();
            footprint = ShellWatchGrid.Footprint.of(b.minX, b.minZ, b.maxX, b.maxZ);
        }
    }

    private void index(Slot slot, boolean add) {
        indexCells(grid, slot, slot.footprint, add);
        slot.retired = !add;
        topology++;
    }

    private static void indexCells(Long2ObjectOpenHashMap<ArrayList<Slot>> grid, Slot slot,
                                   ShellWatchGrid.Footprint f, boolean add) {
        for (int cx = f.minX() >> 3; cx <= f.maxX() >> 3; cx++)
            for (int cz = f.minZ() >> 3; cz <= f.maxZ() >> 3; cz++) {
                long key = ShellWatchGrid.cell(cx, cz);
                if (add) grid.computeIfAbsent(key, k -> new ArrayList<>()).add(slot);
                else {
                    var list = grid.get(key);
                    list.remove(slot);
                    if (list.isEmpty()) grid.remove(key);
                }
            }
    }

    // onUnload may precede markAndNotifyBlock in the same tick. Index the former owner now,
    // before the removal notification, not only at END when getChunkNow may already be null.
    void detach(MultiblockControllerMachine machine) {
        if (active.isEmpty()) return;
        long key = machine.getPos().asLong();
        var slot = active.get(key);
        if (slot == null || slot.owner != System.identityHashCode(machine)) return;
        active.remove(key);
        if (!machine.isFormed()) index(slot, false);
        else {
            // A pathological burst may contain already-cancelled keys. Evict instead of
            // losing the only end-of-tick check for a still-pending image.
            if (detaching.size() == MAX_DORMANT) forgetDormant(detaching.dequeueLong());
            sleep(key, slot);
            detaching.enqueue(key);
        }
    }

    void partChanged(BlockPos pos, BlockState before, BlockState after) {
        // Also cover the reverse order: owner notification before onUnload.
        if (!active.isEmpty() && before.getBlock() instanceof com.gregtechceu.gtceu.api.block.IMachineBlock) {
            long key = pos.asLong();
            if (active.containsKey(key) && ShellFootprint.controllerChanged(before, after))
                index(active.remove(key), false);
        }
        if (dormantParts.isEmpty()) return;
        var bucket = dormantParts.get(ShellWatchGrid.key(pos.getX() >> 4, pos.getZ() >> 4));
        if (bucket == null) return;
        for (int i = bucket.size() - 1; i >= 0; i--) {
            var s = bucket.get(i);
            if (s.blocks.broken(pos, before, after)) forgetDormant(s.shape.controller().asLong());
        }
    }

    void watch(UUID player, int x, int z, boolean add) {
        var view = add ? viewers.computeIfAbsent(player, k -> new View()) : viewers.get(player);
        if (view == null) return;
        long key = ShellWatchGrid.key(x, z);
        long old = view.cells.get(key);
        long next = add ? old | ShellWatchGrid.bit(x, z) : old & ~ShellWatchGrid.bit(x, z);
        if (old == next) return;
        if (next == 0) view.cells.remove(key);
        else view.cells.put(key, next);
        view.version = -1;
    }

    void forget(UUID player) { viewers.remove(player); }

    void forge(MultiblockControllerMachine machine, boolean add) {
        if (!FORGE.equals(machine.getDefinition().getId())) return;
        if (add) forges.add(machine.getPos().asLong());
        else forges.remove(machine.getPos().asLong());
    }

    void begin() { tick++; }

    private static long chunk(BlockPos p) {
        return net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4);
    }

    // Also invalidate on a reload with no watching player: a controller may have been removed
    // while the area was loaded for reasons entirely unrelated to a client camera.
    void loadedChunk(long chunk) {
        var keys = dormantChunks.remove(chunk);
        if (keys == null) return;
        var it = keys.iterator();
        while (it.hasNext()) {
            var stale = dormant.remove(it.nextLong());
            if (stale != null) {
                indexCells(dormantParts, stale, stale.blocks.cells(), false);
                index(stale, false);
            }
        }
    }

    private void forgetDormant(long key) {
        var stale = dormant.remove(key);
        if (stale == null) return;
        indexCells(dormantParts, stale, stale.blocks.cells(), false);
        long chunk = chunk(stale.shape.controller());
        var keys = dormantChunks.get(chunk);
        if (keys != null) {
            keys.remove(key);
            if (keys.isEmpty()) dormantChunks.remove(chunk);
        }
        index(stale, false);
    }

    private void offer(MultiblockControllerMachine machine, Kind kind, int variant, BlockPos origin,
                       Matrix4f basis, AABB bounds, Motion motion) {
        if (bounds == null || basis == null || !machine.isFormed() || machine.getHolder().self().isRemoved()) return;
        var controller = machine.getPos();
        long key = controller.asLong();
        int owner = System.identityHashCode(machine);
        int axes = Shape.encode(basis);
        if (axes < 0) return; // a non-cardinal third-party transform stays local
        var slot = active.get(key);
        if (slot == null || slot.owner != owner || slot.shape.kind() != kind || slot.shape.variant() != variant
                || slot.shape.axes() != axes || !slot.shape.origin().equals(origin)
                || !slot.shape.bounds().equals(bounds)) {
            if (slot != null) index(slot, false);
            forgetDormant(key);
            slot = new Slot(owner, new Shape(++nextIdentity, controller.immutable(), kind, variant,
                    origin.immutable(), axes, bounds), ShellFootprint.of(machine));
            active.put(key, slot);
            index(slot, true);
        }
        slot.seen = tick;
        if (!motion.equivalent(slot.motion)) slot.motion = motion;
    }

    void collapse(MultiblockControllerMachine machine, DraconicModel.Placement placement, AABB bounds) {
        offer(machine, Kind.COLLAPSE, 0, placement.origin(), placement.basis(), bounds, Motion.STILL);
    }

    /** One sweep of the loaded shell arrays, after the existing animation clocks have ticked.
     * No searching through volume interiors or inventory/recipe serialization. */
    void finish(ServerLevel level, DraconicVolumes v) {
        long now = level.getGameTime();
        for (var s : v.looms()) {
            var m = s.machine;
            boolean run = m.getRecipeLogic().isWorking();
            offer(m, Kind.LOOM, 0, s.center, IDENTITY, s.renderBounds,
                    Motion.simple(run ? RUN : 0, run ? 0 : s.phase(), 0, 0));
        }
        for (var s : v.stations()) {
            var m = s.machine;
            if (s.center != null) offer(m, Kind.STATION, 0, BlockPos.containing(s.center), s.basis, s.bounds,
                    Motion.simple(m.isFieldActive() ? RUN : 0, m.getFieldStart(), 0, m.installedArrays()));
        }
        for (var s : v.terminals()) {
            var m = s.machine;
            if (s.placement() != null) offer(m, Kind.TERMINAL, 0, s.placement().origin(), s.glbBasis, s.bounds,
                    Motion.simple(0, m.getActiveStart(), m.getVerdictTick(), m.getVerdictKind()));
        }
        for (var s : v.presses()) {
            var l = s.layout();
            if (l == null) continue;
            long start = s.machine.pressStart();
            offer(s.machine, Kind.PRESS, 0, l.placement().origin(), l.glbBasis(), l.bounds(),
                    Motion.simple(start != InfinitySingularityCompressorMachine.IDLE ? RUN : 0, start, 0, 0));
        }
        for (var s : v.orbital()) {
            if (!s.spec.supportsShellView()) continue;
            var l = s.layout();
            if (l == null) continue;
            var logic = s.spec != OrbitalMachineShell.Spec.DRAGON && s.machine instanceof WorkableMultiblockMachine w
                    ? w.getRecipeLogic() : null;
            boolean enabled = logic != null && logic.isWorkingEnabled();
            int mode = enabled && logic.isWorking() ? RUN
                    : enabled && logic.getStatus() == RecipeLogic.Status.IDLE ? IDLE : 0;
            offer(s.machine, Kind.ORBITAL, s.spec.ordinal(), l.placement().origin(), l.glbBasis(), l.bounds(),
                    Motion.simple(mode, 0, 0, 0));
        }
        for (var s : v.meridians()) {
            var l = s.layout();
            if (l != null) offer(s.machine, Kind.MERIDIAN, 0, l.placement().origin(), l.glbBasis(), l.bounds(),
                    Motion.simple(0, s.clock.start(), 0, 0));
        }
        for (var s : v.charts()) {
            var l = s.layout();
            if (l == null) continue;
            int flags = disabled(s.machine) | (s.machine.getRecipeLogic().isWorking() || s.clock.driving(now) ? RUN : 0)
                    | (s.clock.compressing(now) ? COMPRESS : 0);
            offer(s.machine, Kind.CHART, 0, l.placement().origin(), l.basis(), l.bounds(),
                    Motion.simple(flags, 0, s.clock.arrays(), 0));
        }
        for (var s : v.eyes()) {
            var l = s.layout();
            if (l != null) offer(s.machine, Kind.EYE, 0, l.placement().origin(), l.basis(), l.bounds(),
                    Motion.simple(disabled(s.machine) | (s.machine.getRecipeLogic().isWorking() ? RUN : 0), 0, 0, 0));
        }
        for (var s : v.gates()) {
            var l = s.layout();
            if (l != null) offer(s.machine, Kind.GATE, 0, l.placement().origin(), l.basis(), l.bounds(),
                    new Motion(disabled(s.machine), 0, 0, 0, s.frame(now), null));
        }
        for (var s : v.weatherAnchors()) {
            var l = s.layout();
            if (l != null) offer(s.machine, Kind.WEATHER, 0, l.placement().origin(), l.glbBasis(), l.bounds(),
                    Motion.simple(s.machine.isAnchoring() ? RUN : 0, 0, 0, s.machine.getSelectedModes()));
        }
        for (var s : v.thrones()) {
            var l = s.layout();
            if (l != null) offer(s.machine, Kind.THRONE, s.kind, l.placement().origin(), l.basis(), l.bounds(),
                    new Motion(0, 0, 0, 0, null, s.frame(now)));
        }
        if (!forges.isEmpty()) {
            var it = forges.iterator();
            while (it.hasNext()) {
                var p = BlockPos.of(it.nextLong());
                var chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                if (chunk == null || !(chunk.getBlockEntities().get(p) instanceof IMachineBlockEntity holder)
                        || !(holder.getMetaMachine() instanceof WorkableMultiblockMachine m)
                        || !FORGE.equals(m.getDefinition().getId()) || !m.isFormed() || !m.getRecipeLogic().isWorking()) continue;
                var place = DraconicModel.Placement.at(m, m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped(), 30, -106);
                offer(m, Kind.FORGE, 0, place.origin(), place.basis().scale(-1, 1, -1),
                        AABB.ofSize(place.center(), 94, 94, 94), Motion.STILL);
            }
        }
        prune(level);
        if (viewers.isEmpty()) return;
        var it = viewers.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer player && player.serverLevel() == level)
                e.getValue().send(level, player);
            else it.remove();
        }
    }

    private static int disabled(MultiblockControllerMachine m) {
        return IGTLRenderDisabled.isRenderDisabled(m) ? OFF : 0;
    }

    private static boolean loaded(ServerLevel level, BlockPos p) {
        return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
    }

    private void sleep(long key, Slot slot) {
        dormant.put(key, slot);
        indexCells(dormantParts, slot, slot.blocks.cells(), true);
        dormantChunks.computeIfAbsent(chunk(slot.shape.controller()), k -> new LongOpenHashSet()).add(key);
        if (dormant.size() > MAX_DORMANT) forgetDormant(dormant.firstLongKey());
    }

    private void prune(ServerLevel level) {
        while (!detaching.isEmpty()) {
            long key = detaching.dequeueLong();
            var slot = dormant.get(key);
            if (slot != null && loaded(level, slot.shape.controller())) forgetDormant(key);
        }
        if (active.isEmpty()) return;
        var it = active.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            var e = it.next();
            var slot = e.getValue();
            if (slot.seen == tick) continue;
            // With a loaded controller chunk, disappearance means teardown: revoke immediately.
            // When the server really unloaded the owner, retain only its last immutable visual,
            // never a chunk ticket. A nearby player may be seeing the opposite edge for the first time.
            if (loaded(level, slot.shape.controller())) index(slot, false);
            else sleep(e.getLongKey(), slot);
            it.remove();
        }
    }

    private static final class Lease {
        final Slot slot;
        Motion sent;
        long last;
        Lease(Slot slot) { this.slot = slot; }
    }

    static long clip(long key, long bits, int x, int z, int radius) {
        int x0 = (int)(key >> 32) << 3, z0 = (int)key << 3;
        // The farthest corner being inside implies the whole 8x8 cell is inside.
        int farX = x0 + (x - x0 < 4 ? 7 : 0), farZ = z0 + (z - z0 < 4 ? 7 : 0);
        if (ChunkMap.isChunkInRange(farX, farZ, x, z, radius)) return bits;
        int nearestX = Math.max(x0, Math.min(x0 + 7, x));
        int nearestZ = Math.max(z0, Math.min(z0 + 7, z));
        if (!ChunkMap.isChunkInRange(nearestX, nearestZ, x, z, radius)) return 0;
        for (long scan = bits; scan != 0; scan &= scan - 1) {
            int bit = Long.numberOfTrailingZeros(scan);
            if (!ChunkMap.isChunkInRange(x0 + (bit & 7), z0 + (bit >> 3), x, z, radius))
                bits &= ~(1L << bit);
        }
        return bits;
    }

    private final class View {
        final Long2LongOpenHashMap cells = new Long2LongOpenHashMap();
        final Long2ObjectOpenHashMap<Lease> leases = new Long2ObjectOpenHashMap<>();
        final ArrayList<Lease> rotation = new ArrayList<>();
        int cursor;
        long version = -1;

        int lastX, lastZ, lastRadius = -1;

        // Some chunk-tracking optimizers call ServerPlayer.untrackChunk directly, bypassing
        // Forge's UnWatch event. Retain only chunks both sent and still in the real tracking
        // circle. Neither radius nor movement alone can grant a previously unwatched chunk.
        private void reconcile(ServerLevel level, ServerPlayer player) {
            var center = player.getLastSectionPos();
            int x = center.x(), z = center.z();
            int radius = level.getServer().getPlayerList().getViewDistance();
            if (version != -1 && lastX == x && lastZ == z && lastRadius == radius) return;
            lastX = x;
            lastZ = z;
            lastRadius = radius;
            version = -1;
            var it = cells.long2LongEntrySet().fastIterator();
            while (it.hasNext()) {
                var cell = it.next();
                long bits = clip(cell.getLongKey(), cell.getLongValue(), x, z, radius);
                if (bits == 0) it.remove();
                else cell.setValue(bits);
            }
        }

        boolean watched(int x, int z) {
            return (cells.get(ShellWatchGrid.key(x, z)) & ShellWatchGrid.bit(x, z)) != 0;
        }

        // Keep a two-chunk handoff band while the real controller is still available.
        boolean interior(BlockPos controller) {
            int x = controller.getX() >> 4, z = controller.getZ() >> 4;
            return watched(x, z) && watched(x - 2, z) && watched(x + 2, z)
                    && watched(x, z - 2) && watched(x, z + 2);
        }

        void rebuild(ServerPlayer player, ArrayList<Long> removed) {
            version = topology;
            if (grid.isEmpty() && leases.isEmpty()) return;
            var candidates = new Long2ObjectOpenHashMap<Slot>();
            var ci = cells.long2LongEntrySet().fastIterator();
            while (ci.hasNext()) {
                var cell = ci.next();
                var bucket = grid.get(cell.getLongKey());
                if (bucket == null) continue;
                for (int i = 0; i < bucket.size(); i++) {
                    var s = bucket.get(i);
                    if ((s.footprint.mask(cell.getLongKey()) & cell.getLongValue()) != 0
                            && !interior(s.shape.controller())) candidates.put(s.shape.identity(), s);
                }
            }
            if (candidates.size() > ShellBridge.CAPACITY) {
                var nearest = new ArrayList<>(candidates.values());
                var eye = player.position();
                nearest.sort(Comparator.comparingDouble(s -> s.shape.bounds().distanceToSqr(eye)));
                for (int i = ShellBridge.CAPACITY; i < nearest.size(); i++)
                    candidates.remove(nearest.get(i).shape.identity());
            }
            var it = leases.long2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                var e = it.next();
                if (candidates.remove(e.getLongKey()) != null) continue;
                if (e.getValue().sent != null) removed.add(e.getLongKey());
                it.remove();
            }
            for (var s : candidates.values()) leases.put(s.shape.identity(), new Lease(s));
            rotation.clear();
            rotation.addAll(leases.values());
            if (cursor >= rotation.size()) cursor = 0;
        }

        void send(ServerLevel level, ServerPlayer player) {
            reconcile(level, player);
            if (version == topology && rotation.isEmpty()) return;
            ArrayList<Long> removed = null;
            if (version != topology) {
                removed = new ArrayList<>();
                rebuild(player, removed);
            }
            ArrayList<ShellImage> updates = null;
            int n = rotation.size();
            for (int i = 0; i < n; i++) {
                var lease = rotation.get(cursor);
                if (++cursor == n) cursor = 0;
                var s = lease.slot;
                if (s.seen != tick && !s.retired && loaded(level, s.shape.controller())) {
                    // Never renew an image from before a reload. If the owner re-formed, offer()
                    // above already replaced its identity. Otherwise the new chunk is authoritative.
                    forgetDormant(s.shape.controller().asLong());
                }
                if (s.retired) {
                    if (lease.sent != null) {
                        if (removed == null) removed = new ArrayList<>();
                        removed.add(s.shape.identity());
                        lease.sent = null;
                    }
                    continue;
                }
                if (lease.sent == s.motion && tick - lease.last < ShellBridge.RENEW) continue;
                if (updates == null) updates = new ArrayList<>();
                updates.add(new ShellImage(s.shape, s.motion));
                lease.sent = s.motion;
                lease.last = tick;
                if (updates.size() == ShellBridge.BATCH) break;
            }
            if ((removed == null || removed.isEmpty()) && updates == null) return;
            ShellBridge.send(player, new ShellBridge.Delta(level.dimension().location(), ++revision,
                    removed == null ? java.util.List.of() : removed,
                    updates == null ? java.util.List.of() : updates));
        }
    }
}

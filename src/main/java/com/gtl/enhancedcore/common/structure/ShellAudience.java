// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic.Status;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.ImpulseShell.Layout;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell.Spec;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import com.gtl.enhancedcore.common.structure.ShellImage.Shape;
import com.gtl.enhancedcore.common.structure.ShellWatchGrid.Footprint;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix4f;

final class ShellAudience {
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final int MAX_DORMANT = 1024;
    private final HashMap<UUID, ShellAudience.View> viewers = new HashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<ShellAudience.Slot>> grid = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ArrayList<ShellAudience.Slot>> dormantParts = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ShellAudience.Slot> active = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectLinkedOpenHashMap<ShellAudience.Slot> dormant = new Long2ObjectLinkedOpenHashMap<>();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> dormantChunks = new Long2ObjectOpenHashMap<>();
    private final LongArrayFIFOQueue detaching = new LongArrayFIFOQueue();
    private long tick;
    private long topology;
    private long revision;
    private long nextIdentity;

    private void index(ShellAudience.Slot slot, boolean add) {
        indexCells(this.grid, slot, slot.footprint, add);
        slot.retired = !add;
        this.topology++;
    }

    private static void indexCells(Long2ObjectOpenHashMap<ArrayList<ShellAudience.Slot>> grid, ShellAudience.Slot slot, Footprint f, boolean add) {
        for (int cx = f.minX() >> 3; cx <= f.maxX() >> 3; cx++) {
            for (int cz = f.minZ() >> 3; cz <= f.maxZ() >> 3; cz++) {
                long key = ShellWatchGrid.cell(cx, cz);
                if (add) {
                    grid.computeIfAbsent(key, k -> new ArrayList<>()).add(slot);
                } else {
                    ArrayList<ShellAudience.Slot> list = grid.get(key);
                    list.remove(slot);
                    if (list.isEmpty()) {
                        grid.remove(key);
                    }
                }
            }
        }
    }

    void detach(MultiblockControllerMachine machine) {
        if (!this.active.isEmpty()) {
            long key = machine.getPos().asLong();
            ShellAudience.Slot slot = this.active.get(key);
            if (slot != null && slot.owner == System.identityHashCode(machine)) {
                this.active.remove(key);
                if (!machine.isFormed()) {
                    this.index(slot, false);
                } else {
                    if (this.detaching.size() == 1024) {
                        this.forgetDormant(this.detaching.dequeueLong());
                    }

                    this.sleep(key, slot);
                    this.detaching.enqueue(key);
                }
            }
        }
    }

    void partChanged(BlockPos pos, BlockState before, BlockState after) {
        if (!this.active.isEmpty() && before.getBlock() instanceof IMachineBlock) {
            long key = pos.asLong();
            if (this.active.containsKey(key) && ShellFootprint.controllerChanged(before, after)) {
                this.index(this.active.remove(key), false);
            }
        }

        if (!this.dormantParts.isEmpty()) {
            ArrayList<ShellAudience.Slot> bucket = this.dormantParts.get(ShellWatchGrid.key(pos.getX() >> 4, pos.getZ() >> 4));
            if (bucket != null) {
                for (int i = bucket.size() - 1; i >= 0; i--) {
                    ShellAudience.Slot s = bucket.get(i);
                    if (s.blocks.broken(pos, before, after)) {
                        this.forgetDormant(s.shape.controller().asLong());
                    }
                }
            }
        }
    }

    void watch(UUID player, int x, int z, boolean add) {
        ShellAudience.View view = add ? this.viewers.computeIfAbsent(player, k -> new ShellAudience.View()) : this.viewers.get(player);
        if (view != null) {
            long key = ShellWatchGrid.key(x, z);
            long old = view.cells.get(key);
            long next = add ? old | ShellWatchGrid.bit(x, z) : old & ~ShellWatchGrid.bit(x, z);
            if (old != next) {
                if (next == 0L) {
                    view.cells.remove(key);
                } else {
                    view.cells.put(key, next);
                }

                view.version = -1L;
            }
        }
    }

    void forget(UUID player) {
        this.viewers.remove(player);
    }

    void begin() {
        this.tick++;
    }

    private static long chunk(BlockPos p) {
        return ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4);
    }

    void loadedChunk(long chunk) {
        LongOpenHashSet keys = this.dormantChunks.remove(chunk);
        if (keys != null) {
            LongIterator it = keys.iterator();

            while (it.hasNext()) {
                ShellAudience.Slot stale = this.dormant.remove(it.nextLong());
                if (stale != null) {
                    indexCells(this.dormantParts, stale, stale.blocks.cells(), false);
                    this.index(stale, false);
                }
            }
        }
    }

    private void forgetDormant(long key) {
        ShellAudience.Slot stale = this.dormant.remove(key);
        if (stale != null) {
            indexCells(this.dormantParts, stale, stale.blocks.cells(), false);
            long chunk = chunk(stale.shape.controller());
            LongOpenHashSet keys = this.dormantChunks.get(chunk);
            if (keys != null) {
                keys.remove(key);
                if (keys.isEmpty()) {
                    this.dormantChunks.remove(chunk);
                }
            }

            this.index(stale, false);
        }
    }

    private void offer(MultiblockControllerMachine machine, Kind kind, int variant, BlockPos origin, Matrix4f basis, AABB bounds, Motion motion) {
        this.offer(machine, kind, variant, origin, basis, bounds, motion, null);
    }

    private void offer(
        MultiblockControllerMachine machine, Kind kind, int variant, BlockPos origin, Matrix4f basis, AABB bounds, Motion motion, Direction nativeFront
    ) {
        if (bounds != null && basis != null && machine.isFormed() && !machine.getHolder().self().isRemoved()) {
            BlockPos controller = machine.getPos();
            long key = controller.asLong();
            int owner = System.identityHashCode(machine);
            int axes = Shape.encode(basis);
            if (axes >= 0) {
                ShellAudience.Slot slot = this.active.get(key);
                if (slot == null
                    || slot.owner != owner
                    || slot.shape.kind() != kind
                    || slot.shape.variant() != variant
                    || slot.shape.axes() != axes
                    || !slot.shape.origin().equals(origin)
                    || !slot.shape.bounds().equals(bounds)) {
                    if (slot != null) {
                        this.index(slot, false);
                    }

                    this.forgetDormant(key);
                    slot = new ShellAudience.Slot(
                        owner,
                        new Shape(++this.nextIdentity, controller.immutable(), kind, variant, origin.immutable(), axes, bounds),
                        ShellFootprint.of(machine, nativeFront)
                    );
                    this.active.put(key, slot);
                    this.index(slot, true);
                }

                slot.seen = this.tick;
                if (!motion.equivalent(slot.motion)) {
                    slot.motion = motion;
                }
            }
        }
    }

    void collapse(MultiblockControllerMachine machine, Placement placement, AABB bounds) {
        this.offer(machine, Kind.COLLAPSE, 0, placement.origin(), placement.basis(), bounds, Motion.STILL);
    }

    void finish(ServerLevel level, DraconicVolumes v) {
        long now = level.getGameTime();

        for (AggregationShell s : v.looms()) {
            WorkableMultiblockMachine m = s.machine;
            boolean run = m.getRecipeLogic().isWorking();
            this.offer(m, Kind.LOOM, 0, s.center, s.basis, s.renderBounds, Motion.simple(run ? 1 : 0, run ? 0L : s.phase(), 0L, 0));
        }

        for (StellarShell s : v.stations()) {
            StellarVortexSpaceStationMachine m = s.machine;
            if (s.center != null) {
                this.offer(
                    m,
                    Kind.STATION,
                    0,
                    BlockPos.containing(s.center),
                    s.basis,
                    s.bounds,
                    Motion.simple(m.isFieldActive() ? 1 : 0, m.getFieldStart(), 0L, m.installedArrays())
                );
            }
        }

        for (CausalityShell sx : v.terminals()) {
            CausalityTerminalMachine m = sx.machine;
            if (sx.placement() != null) {
                this.offer(
                    m,
                    Kind.TERMINAL,
                    0,
                    sx.placement().origin(),
                    sx.glbBasis,
                    sx.bounds,
                    Motion.simple(0, m.getActiveStart(), m.getVerdictTick(), m.getVerdictKind())
                );
            }
        }

        for (ImpulseShell sxx : v.presses()) {
            Layout l = sxx.layout();
            if (l != null) {
                long start = sxx.machine.pressStart();
                this.offer(
                    sxx.machine, Kind.PRESS, 0, l.placement().origin(), l.glbBasis(), l.bounds(), Motion.simple(start != Long.MIN_VALUE ? 1 : 0, start, 0L, 0)
                );
            }
        }

        for (OrbitalMachineShell sxxx : v.orbital()) {
            if (sxxx.spec.supportsShellView()) {
                com.gtl.enhancedcore.common.structure.OrbitalMachineShell.Layout l = sxxx.layout();
                if (l != null) {
                    RecipeLogic logic = sxxx.spec != Spec.DRAGON && sxxx.machine instanceof WorkableMultiblockMachine w ? w.getRecipeLogic() : null;
                    boolean enabled = logic != null && logic.isWorkingEnabled();
                    int mode = enabled && logic.isWorking() ? 1 : (enabled && logic.getStatus() == Status.IDLE ? 4 : 0);
                    this.offer(
                        sxxx.machine, Kind.ORBITAL, sxxx.spec.ordinal(), l.placement().origin(), l.glbBasis(), l.bounds(), Motion.simple(mode, 0L, 0L, 0)
                    );
                }
            }
        }

        for (MeridianShell sxxxx : v.meridians()) {
            com.gtl.enhancedcore.common.structure.MeridianShell.Layout l = sxxxx.layout();
            if (l != null) {
                this.offer(sxxxx.machine, Kind.MERIDIAN, 0, l.placement().origin(), l.glbBasis(), l.bounds(), Motion.simple(0, sxxxx.clock.start(), 0L, 0));
            }
        }

        for (AstrographShell sxxxxx : v.charts()) {
            com.gtl.enhancedcore.common.structure.AstrographShell.Layout l = sxxxxx.layout();
            if (l != null) {
                int flags = disabled(sxxxxx.machine)
                    | (!sxxxxx.machine.getRecipeLogic().isWorking() && !sxxxxx.clock.driving(now) ? 0 : 1)
                    | (sxxxxx.clock.compressing(now) ? 8 : 0);
                this.offer(sxxxxx.machine, Kind.CHART, 0, l.placement().origin(), l.basis(), l.bounds(), Motion.simple(flags, 0L, sxxxxx.clock.arrays(), 0));
            }
        }

        for (HarmonyShell sxxxxxx : v.eyes()) {
            com.gtl.enhancedcore.common.structure.HarmonyShell.Layout l = sxxxxxx.layout();
            if (l != null) {
                this.offer(
                    sxxxxxx.machine,
                    Kind.EYE,
                    0,
                    l.placement().origin(),
                    l.basis(),
                    l.bounds(),
                    Motion.simple(disabled(sxxxxxx.machine) | (sxxxxxx.machine.getRecipeLogic().isWorking() ? 1 : 0), 0L, 0L, 0)
                );
            }
        }

        for (GateShell sxxxxxxx : v.gates()) {
            com.gtl.enhancedcore.common.structure.GateShell.Layout l = sxxxxxxx.layout();
            if (l != null) {
                this.offer(
                    sxxxxxxx.machine,
                    Kind.GATE,
                    0,
                    l.placement().origin(),
                    l.basis(),
                    l.bounds(),
                    new Motion(disabled(sxxxxxxx.machine), 0L, 0L, 0, sxxxxxxx.frame(now), null)
                );
            }
        }

        for (WeatherAnchorShell sxxxxxxxx : v.weatherAnchors()) {
            com.gtl.enhancedcore.common.structure.WeatherAnchorShell.Layout l = sxxxxxxxx.layout();
            if (l != null) {
                this.offer(
                    sxxxxxxxx.machine,
                    Kind.WEATHER,
                    0,
                    l.placement().origin(),
                    l.glbBasis(),
                    l.bounds(),
                    Motion.simple(sxxxxxxxx.machine.isAnchoring() ? 1 : 0, 0L, 0L, sxxxxxxxx.machine.getSelectedModes())
                );
            }
        }

        for (ThroneShell sxxxxxxxxx : v.thrones()) {
            com.gtl.enhancedcore.common.structure.ThroneShell.Layout l = sxxxxxxxxx.layout();
            if (l != null) {
                this.offer(
                    sxxxxxxxxx.machine,
                    Kind.THRONE,
                    sxxxxxxxxx.kind,
                    l.placement().origin(),
                    l.basis(),
                    l.bounds(),
                    new Motion(0, 0L, 0L, 0, null, sxxxxxxxxx.frame(now))
                );
            }
        }

        for (Culture1Site sxxxxxxxxxx : v.culture1s()) {
            if (sxxxxxxxxxx.formed()) {
                this.offer(sxxxxxxxxxx.machine, Kind.FORGE, 0, sxxxxxxxxxx.site.origin(), sxxxxxxxxxx.site.basis(), sxxxxxxxxxx.bounds, sxxxxxxxxxx.motion());
            }
        }

        for (Bagua2Site sxxxxxxxxxxx : v.bagua2s()) {
            if (sxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxx.machine, Kind.FORGE, 0, sxxxxxxxxxxx.site.origin(), sxxxxxxxxxxx.site.basis(), sxxxxxxxxxxx.bounds, sxxxxxxxxxxx.motion()
                );
            }
        }

        for (NeutronAna2Site sxxxxxxxxxxxx : v.neutronAna2s()) {
            if (sxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxx.machine, Kind.FORGE, 0, sxxxxxxxxxxxx.site.origin(), sxxxxxxxxxxxx.site.basis(), sxxxxxxxxxxxx.bounds, sxxxxxxxxxxxx.motion()
                );
            }
        }

        for (Elevator22Site sxxxxxxxxxxxxx : v.elevator22s()) {
            if (sxxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxxx.machine,
                    Kind.FORGE,
                    0,
                    sxxxxxxxxxxxxx.site.origin(),
                    sxxxxxxxxxxxxx.site.basis(),
                    sxxxxxxxxxxxxx.bounds,
                    sxxxxxxxxxxxxx.motion()
                );
            }
        }

        for (Mixer1Site sxxxxxxxxxxxxxx : v.mixer1s()) {
            if (sxxxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxxxx.machine,
                    Kind.FORGE,
                    0,
                    sxxxxxxxxxxxxxx.site.origin(),
                    sxxxxxxxxxxxxxx.site.basis(),
                    sxxxxxxxxxxxxxx.bounds,
                    sxxxxxxxxxxxxxx.motion()
                );
            }
        }

        for (Syphon1Site sxxxxxxxxxxxxxxx : v.syphon1s()) {
            if (sxxxxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxxxxx.machine,
                    Kind.FORGE,
                    0,
                    sxxxxxxxxxxxxxxx.site.origin(),
                    sxxxxxxxxxxxxxxx.site.basis(),
                    sxxxxxxxxxxxxxxx.bounds,
                    sxxxxxxxxxxxxxxx.motion(),
                    sxxxxxxxxxxxxxxx.facing()
                );
            }
        }

        for (Aep1Site sxxxxxxxxxxxxxxxx : v.aep1s()) {
            if (sxxxxxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxxxxxx.machine,
                    Kind.FORGE,
                    0,
                    sxxxxxxxxxxxxxxxx.site.origin(),
                    sxxxxxxxxxxxxxxxx.site.basis(),
                    sxxxxxxxxxxxxxxxx.bounds,
                    sxxxxxxxxxxxxxxxx.motion()
                );
            }
        }

        for (Spc21Site sxxxxxxxxxxxxxxxxx : v.spc21s()) {
            if (sxxxxxxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxxxxxxx.machine,
                    Kind.FORGE,
                    0,
                    sxxxxxxxxxxxxxxxxx.site.origin(),
                    sxxxxxxxxxxxxxxxxx.site.basis(),
                    sxxxxxxxxxxxxxxxxx.bounds,
                    sxxxxxxxxxxxxxxxxx.motion(),
                    sxxxxxxxxxxxxxxxxx.facing()
                );
            }
        }

        for (Mass1Site sxxxxxxxxxxxxxxxxxx : v.mass1s()) {
            if (sxxxxxxxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxxxxxxxx.machine,
                    Kind.FORGE,
                    0,
                    sxxxxxxxxxxxxxxxxxx.site.origin(),
                    sxxxxxxxxxxxxxxxxxx.site.basis(),
                    sxxxxxxxxxxxxxxxxxx.bounds,
                    sxxxxxxxxxxxxxxxxxx.motion()
                );
            }
        }

        for (Stellar2Site sxxxxxxxxxxxxxxxxxxx : v.stellar2s()) {
            if (sxxxxxxxxxxxxxxxxxxx.formed()) {
                this.offer(
                    sxxxxxxxxxxxxxxxxxxx.machine,
                    Kind.FORGE,
                    0,
                    sxxxxxxxxxxxxxxxxxxx.site.origin(),
                    sxxxxxxxxxxxxxxxxxxx.site.basis(),
                    sxxxxxxxxxxxxxxxxxxx.bounds,
                    sxxxxxxxxxxxxxxxxxxx.motion()
                );
            }
        }

        this.prune(level);
        if (!this.viewers.isEmpty()) {
            Iterator<Entry<UUID, ShellAudience.View>> it = this.viewers.entrySet().iterator();

            while (it.hasNext()) {
                Entry<UUID, ShellAudience.View> e = it.next();
                if (level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer player && player.serverLevel() == level) {
                    e.getValue().send(level, player);
                } else {
                    it.remove();
                }
            }
        }
    }

    private static int disabled(MultiblockControllerMachine m) {
        return IGTLRenderDisabled.isRenderDisabled(m) ? 2 : 0;
    }

    private static boolean loaded(ServerLevel level, BlockPos p) {
        return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
    }

    private void sleep(long key, ShellAudience.Slot slot) {
        this.dormant.put(key, slot);
        indexCells(this.dormantParts, slot, slot.blocks.cells(), true);
        this.dormantChunks.computeIfAbsent(chunk(slot.shape.controller()), k -> new LongOpenHashSet()).add(key);
        if (this.dormant.size() > 1024) {
            this.forgetDormant(this.dormant.firstLongKey());
        }
    }

    private void prune(ServerLevel level) {
        while (!this.detaching.isEmpty()) {
            long key = this.detaching.dequeueLong();
            ShellAudience.Slot slot = this.dormant.get(key);
            if (slot != null && loaded(level, slot.shape.controller())) {
                this.forgetDormant(key);
            }
        }

        if (!this.active.isEmpty()) {
            ObjectIterator<it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<ShellAudience.Slot>> it = this.active.long2ObjectEntrySet().fastIterator();

            while (it.hasNext()) {
                it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<ShellAudience.Slot> e = it.next();
                ShellAudience.Slot slot = e.getValue();
                if (slot.seen != this.tick) {
                    if (loaded(level, slot.shape.controller())) {
                        this.index(slot, false);
                    } else {
                        this.sleep(e.getLongKey(), slot);
                    }

                    it.remove();
                }
            }
        }
    }

    static long clip(long key, long bits, int x, int z, int radius) {
        int x0 = (int)(key >> 32) << 3;
        int z0 = (int)key << 3;
        int farX = x0 + (x - x0 < 4 ? 7 : 0);
        int farZ = z0 + (z - z0 < 4 ? 7 : 0);
        if (ChunkMap.isChunkInRange(farX, farZ, x, z, radius)) {
            return bits;
        } else {
            int nearestX = Math.max(x0, Math.min(x0 + 7, x));
            int nearestZ = Math.max(z0, Math.min(z0 + 7, z));
            if (!ChunkMap.isChunkInRange(nearestX, nearestZ, x, z, radius)) {
                return 0L;
            } else {
                for (long scan = bits; scan != 0L; scan &= scan - 1L) {
                    int bit = Long.numberOfTrailingZeros(scan);
                    if (!ChunkMap.isChunkInRange(x0 + (bit & 7), z0 + (bit >> 3), x, z, radius)) {
                        bits &= ~(1L << bit);
                    }
                }

                return bits;
            }
        }
    }

    private static final class Lease {
        final ShellAudience.Slot slot;
        Motion sent;
        long last;

        Lease(ShellAudience.Slot slot) {
            this.slot = slot;
        }
    }

    private static final class Slot {
        final int owner;
        final Shape shape;
        final ShellFootprint blocks;
        final Footprint footprint;
        Motion motion;
        long seen;
        boolean retired;

        Slot(int owner, Shape shape, ShellFootprint blocks) {
            this.blocks = blocks;
            this.owner = owner;
            this.shape = shape;
            AABB b = shape.bounds();
            this.footprint = Footprint.of(b.minX, b.minZ, b.maxX, b.maxZ);
        }
    }

    private final class View {
        final Long2LongOpenHashMap cells = new Long2LongOpenHashMap();
        final Long2ObjectOpenHashMap<ShellAudience.Lease> leases = new Long2ObjectOpenHashMap<>();
        final ArrayList<ShellAudience.Lease> rotation = new ArrayList<>();
        int cursor;
        long version = -1L;
        int lastX;
        int lastZ;
        int lastRadius = -1;

        private void reconcile(ServerLevel level, ServerPlayer player) {
            SectionPos center = player.getLastSectionPos();
            int x = center.x();
            int z = center.z();
            int radius = level.getServer().getPlayerList().getViewDistance();
            if (this.version == -1L || this.lastX != x || this.lastZ != z || this.lastRadius != radius) {
                this.lastX = x;
                this.lastZ = z;
                this.lastRadius = radius;
                this.version = -1L;
                ObjectIterator<it.unimi.dsi.fastutil.longs.Long2LongMap.Entry> it = this.cells.long2LongEntrySet().fastIterator();

                while (it.hasNext()) {
                    it.unimi.dsi.fastutil.longs.Long2LongMap.Entry cell = it.next();
                    long bits = ShellAudience.clip(cell.getLongKey(), cell.getLongValue(), x, z, radius);
                    if (bits == 0L) {
                        it.remove();
                    } else {
                        cell.setValue(bits);
                    }
                }
            }
        }

        boolean watched(int x, int z) {
            return (this.cells.get(ShellWatchGrid.key(x, z)) & ShellWatchGrid.bit(x, z)) != 0L;
        }

        boolean interior(BlockPos controller) {
            int x = controller.getX() >> 4;
            int z = controller.getZ() >> 4;
            return this.watched(x, z) && this.watched(x - 2, z) && this.watched(x + 2, z) && this.watched(x, z - 2) && this.watched(x, z + 2);
        }

        void rebuild(ServerPlayer player, ArrayList<Long> removed) {
            this.version = ShellAudience.this.topology;
            if (!ShellAudience.this.grid.isEmpty() || !this.leases.isEmpty()) {
                Long2ObjectOpenHashMap<ShellAudience.Slot> candidates = new Long2ObjectOpenHashMap<>();
                ObjectIterator<it.unimi.dsi.fastutil.longs.Long2LongMap.Entry> ci = this.cells.long2LongEntrySet().fastIterator();

                while (ci.hasNext()) {
                    it.unimi.dsi.fastutil.longs.Long2LongMap.Entry cell = ci.next();
                    ArrayList<ShellAudience.Slot> bucket = ShellAudience.this.grid.get(cell.getLongKey());
                    if (bucket != null) {
                        for (int i = 0; i < bucket.size(); i++) {
                            ShellAudience.Slot s = bucket.get(i);
                            if ((s.footprint.mask(cell.getLongKey()) & cell.getLongValue()) != 0L && !this.interior(s.shape.controller())) {
                                candidates.put(s.shape.identity(), s);
                            }
                        }
                    }
                }

                if (candidates.size() > 256) {
                    ArrayList<ShellAudience.Slot> nearest = new ArrayList<>(candidates.values());
                    Vec3 eye = player.position();
                    nearest.sort(Comparator.comparingDouble(sxx -> sxx.shape.bounds().distanceToSqr(eye)));

                    for (int ix = 256; ix < nearest.size(); ix++) {
                        candidates.remove(nearest.get(ix).shape.identity());
                    }
                }

                ObjectIterator<it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<ShellAudience.Lease>> it = this.leases.long2ObjectEntrySet().fastIterator();

                while (it.hasNext()) {
                    it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<ShellAudience.Lease> e = it.next();
                    if (candidates.remove(e.getLongKey()) == null) {
                        if (e.getValue().sent != null) {
                            removed.add(e.getLongKey());
                        }

                        it.remove();
                    }
                }

                for (ShellAudience.Slot s : candidates.values()) {
                    this.leases.put(s.shape.identity(), new ShellAudience.Lease(s));
                }

                this.rotation.clear();
                this.rotation.addAll(this.leases.values());
                if (this.cursor >= this.rotation.size()) {
                    this.cursor = 0;
                }
            }
        }

        void send(ServerLevel level, ServerPlayer player) {
            this.reconcile(level, player);
            if (this.version != ShellAudience.this.topology || !this.rotation.isEmpty()) {
                ArrayList<Long> removed = null;
                if (this.version != ShellAudience.this.topology) {
                    removed = new ArrayList<>();
                    this.rebuild(player, removed);
                }

                ArrayList<ShellImage> updates = null;
                int n = this.rotation.size();

                for (int i = 0; i < n; i++) {
                    ShellAudience.Lease lease = this.rotation.get(this.cursor);
                    if (++this.cursor == n) {
                        this.cursor = 0;
                    }

                    ShellAudience.Slot s = lease.slot;
                    if (s.seen != ShellAudience.this.tick && !s.retired && ShellAudience.loaded(level, s.shape.controller())) {
                        ShellAudience.this.forgetDormant(s.shape.controller().asLong());
                    }

                    if (s.retired) {
                        if (lease.sent != null) {
                            if (removed == null) {
                                removed = new ArrayList<>();
                            }

                            removed.add(s.shape.identity());
                            lease.sent = null;
                        }
                    } else if (lease.sent != s.motion || ShellAudience.this.tick - lease.last >= 32L) {
                        if (updates == null) {
                            updates = new ArrayList<>();
                        }

                        updates.add(new ShellImage(s.shape, s.motion));
                        lease.sent = s.motion;
                        lease.last = ShellAudience.this.tick;
                        if (updates.size() == 64) {
                            break;
                        }
                    }
                }

                if (removed != null && !removed.isEmpty() || updates != null) {
                    ShellBridge.send(
                        player,
                        new ShellBridge.Delta(
                            level.dimension().location(),
                            ++ShellAudience.this.revision,
                            (List<Long>)(removed == null ? List.of() : removed),
                            (List<ShellImage>)(updates == null ? List.of() : updates)
                        )
                    );
                }
            }
        }
    }
}

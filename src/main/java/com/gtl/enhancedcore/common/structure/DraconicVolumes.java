package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.machine.WeatherAnchorMachine;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Formed layouts are level-owned; worker threads read only the published mesh-hiding snapshot. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class DraconicVolumes {
    public interface Access { DraconicVolumes enhancedcore$draconicVolumes(); }

    public static DraconicVolumes of(Level level) { return ((Access) level).enhancedcore$draconicVolumes(); }

    private record SourceCell(int x, int y, int z, Block block) {}
    private record Facing(Direction front, Direction up, boolean flipped) {}
    private record Entry(Facing facing, DraconicModel.Placement placement, Long2ByteOpenHashMap solid,
                         Long2ObjectOpenHashMap<Block> hidden, AABB bounds) {}
    private record Geometry(List<SourceCell> hidden, LongOpenHashSet cavity) {}
    private record Snapshot(Long2ByteOpenHashMap solid, Long2ObjectOpenHashMap<Block> hidden, List<AABB> bounds) {}
    private static final class Model {
        static final Geometry GEOMETRY = geometry();
    }
    private static final class Masks {
        static final VoxelShape[] SHAPES = shapes();
    }

    private final IdentityHashMap<MultiblockControllerMachine, Entry> controllers = new IdentityHashMap<>();
    private final Set<MultiblockControllerMachine> clientOwners = Collections.newSetFromMap(new IdentityHashMap<>());
    private volatile AggregationShell[] looms = new AggregationShell[0];
    private volatile StellarShell[] stations = new StellarShell[0];
    private volatile CausalityShell[] terminals = new CausalityShell[0];
    private volatile ImpulseShell[] presses = new ImpulseShell[0];
    private volatile MeridianShell[] meridians = new MeridianShell[0];
    private volatile AstrographShell[] charts = new AstrographShell[0];
    public AstrographShell[] charts() { return charts; }
    private volatile FittingShell[] fittings = new FittingShell[0];
    private volatile OreCenterShell[] oreCenters = new OreCenterShell[0];
    private volatile HarmonyShell[] eyes = new HarmonyShell[0];
    public HarmonyShell[] eyes() { return eyes; }
    private volatile ThroneShell[] thrones = new ThroneShell[0];
    public ThroneShell[] thrones() { return thrones; }
    private volatile GateShell[] gates = new GateShell[0];
    public GateShell[] gates() { return gates; }
    private volatile WeatherAnchorShell[] weatherAnchors = new WeatherAnchorShell[0];
    private volatile OrbitalMachineShell[] orbital = new OrbitalMachineShell[0];
    public OrbitalMachineShell[] orbital() { return orbital; }
    private volatile WorkableMultiblockMachine[] factoryAttachments = new WorkableMultiblockMachine[0];
    public WorkableMultiblockMachine[] factoryAttachments() { return factoryAttachments; }
    private static boolean isFactoryAttachment(MultiblockControllerMachine machine) {
        var id = machine.getDefinition().getId();
        return StellarForgeField.ID.equals(id) || com.gtl.enhancedcore.common.machine.ore.OreWorks.ID.equals(id)
                || com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine.ID.equals(id)
                || com.gtl.enhancedcore.common.machine.FactoryPresentation.targets(id) || NeutronActivatorY1.ID.equals(id)
                || com.gtl.enhancedcore.common.machine.Spq4Presentation.target(id)
                && com.gtl.enhancedcore.common.machine.Spq4Presentation.enabled()
                || EicV1Structure.target(id) && EicV1Structure.enabled();
    }
    public MeridianShell[] meridians() { return meridians; }
    public WeatherAnchorShell[] weatherAnchors() { return weatherAnchors; }
    private final LongOpenHashSet pressDirty = new LongOpenHashSet();
    public ImpulseShell[] presses() { return presses; }
    public AggregationShell[] looms() { return looms; }
    public StellarShell[] stations() { return stations; }
    public CausalityShell[] terminals() { return terminals; }
    final ShellAudience views = new ShellAudience();
    private volatile Snapshot snapshot;
    private boolean dirty;

    public void track(MultiblockControllerMachine machine) {
        if (!com.gtl.enhancedcore.common.config.ForeignStructureBoundary.allowMachine(machine)) return;
        var fixture = FittingShell.create(machine);
        if (fixture != null) {
            for (var shell : fittings) if (shell.machine == machine) return;
            var next = java.util.Arrays.copyOf(fittings, fittings.length + 1);
            next[fittings.length] = fixture;
            fittings = next;
            if (machine.getLevel().isClientSide) clientOwners.add(machine);
        }
        if (machine instanceof com.gtl.enhancedcore.common.machine.ore.OreCenterMachine center) {
            for (var shell : oreCenters) if (shell.machine == machine) return;
            var next = java.util.Arrays.copyOf(oreCenters, oreCenters.length + 1);
            next[oreCenters.length] = new OreCenterShell(center);
            oreCenters = next;
        }
        if (ShellBridge.ENABLED && !machine.getLevel().isClientSide) views.forge(machine, true);
        var spec = OrbitalMachineShell.spec(machine);
        if (spec != null) {
            for (var shell : orbital) if (shell.machine == machine) return;
            var next = java.util.Arrays.copyOf(orbital, orbital.length + 1);
            next[orbital.length] = new OrbitalMachineShell(machine, spec);
            orbital = next;
        } else if (machine.getLevel().isClientSide && machine instanceof WorkableMultiblockMachine factory
                && isFactoryAttachment(machine)) {
            for (var existing : factoryAttachments) if (existing == factory) return;
            var next = java.util.Arrays.copyOf(factoryAttachments, factoryAttachments.length + 1);
            next[factoryAttachments.length] = factory;
            factoryAttachments = next;
        } else if (DraconicModel.ID.equals(machine.getDefinition().getId())) controllers.putIfAbsent(machine, null);
        else if (MeridianShell.ID.equals(machine.getDefinition().getId())) {
            for (var shell : meridians) if (shell.machine == machine) return;
            var next = java.util.Arrays.copyOf(meridians, meridians.length + 1);
            next[meridians.length] = new MeridianShell(machine);
            meridians = next;
        } else if (machine instanceof WorkableMultiblockMachine chart && AstrographShell.ID.equals(machine.getDefinition().getId())
                && AstrographShell.enabled()) {
            for (var shell : charts) if (shell.machine == chart) return;
            var next = java.util.Arrays.copyOf(charts, charts.length + 1);
            next[charts.length] = new AstrographShell(chart);
            charts = next;
        } else if (machine instanceof WorkableMultiblockMachine eye && HarmonyShell.ID.equals(machine.getDefinition().getId())
                && HarmonyShell.enabled()) {
            for (var shell : eyes) if (shell.machine == eye) return;
            var next = java.util.Arrays.copyOf(eyes, eyes.length + 1);
            next[eyes.length] = new HarmonyShell(eye);
            eyes = next;
        } else if (machine instanceof ThroneHooks.Access && ThroneHooks.enabled() && ThroneHooks.kind(machine) >= 0) {
            for (var shell : thrones) if (shell.machine == machine) return;
            var next = java.util.Arrays.copyOf(thrones, thrones.length + 1);
            next[thrones.length] = new ThroneShell(machine, ThroneHooks.kind(machine));
            thrones = next;
        } else if (machine instanceof WorkableMultiblockMachine gate && GateShell.ID.equals(machine.getDefinition().getId())
                && GateShell.enabled()) {
            for (var shell : gates) if (shell.machine == gate) return;
            var next = java.util.Arrays.copyOf(gates, gates.length + 1);
            next[gates.length] = new GateShell(gate);
            gates = next;
        } else if (machine instanceof WeatherAnchorMachine weather) {
            for (var shell : weatherAnchors) if (shell.machine == weather) return;
            var next = java.util.Arrays.copyOf(weatherAnchors, weatherAnchors.length + 1);
            next[weatherAnchors.length] = new WeatherAnchorShell(weather);
            weatherAnchors = next;
        } else if (machine instanceof InfinitySingularityCompressorMachine press) {
            for (var shell : presses) if (shell.machine == press) return;
            var next = java.util.Arrays.copyOf(presses, presses.length + 1);
            next[presses.length] = new ImpulseShell(press);
            presses = next;
        } else if (machine instanceof CausalityTerminalMachine terminal) {
            for (var shell : terminals) if (shell.machine == terminal) return;
            var next = java.util.Arrays.copyOf(terminals, terminals.length + 1);
            next[terminals.length] = new CausalityShell(terminal);
            terminals = next;
        } else if (machine instanceof StellarVortexSpaceStationMachine station) {
            for (var shell : stations) if (shell.machine == machine) return;
            var next = java.util.Arrays.copyOf(stations, stations.length + 1);
            next[stations.length] = new StellarShell(station);
            stations = next;
        } else if (machine instanceof WorkableMultiblockMachine loom && CreateAggregation.ID.equals(machine.getDefinition().getId())
                && CreateAggregation.enabled()) {
            for (var shell : looms) if (shell.machine == machine) return;
            var next = java.util.Arrays.copyOf(looms, looms.length + 1);
            next[looms.length] = new AggregationShell(loom);
            looms = next;
        } else return;
        if (machine.getLevel().isClientSide) clientOwners.add(machine);
    }

    public void visualPartChanged(BlockPos pos, BlockState before, BlockState after) {
        if (ShellBridge.ENABLED) views.partChanged(pos, before, after);
    }

    public void untrack(MultiblockControllerMachine machine) {
        if (ShellBridge.ENABLED && machine.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
            if (level.getServer().isSameThread()) views.detach(machine);
            views.forge(machine, false);
        }
        if (!clientOwners.isEmpty()) clientOwners.remove(machine);
        removeShell(machine);
    }

    private void removeShell(MultiblockControllerMachine machine) {
        for (var shell : fittings) if (shell.machine == machine) {
            fittings = java.util.Arrays.stream(fittings).filter(s -> s.machine != machine).toArray(FittingShell[]::new);
            break;
        }
        if (oreCenters.length != 0 && machine instanceof com.gtl.enhancedcore.common.machine.ore.OreCenterMachine)
            oreCenters = java.util.Arrays.stream(oreCenters).filter(s -> s.machine != machine).toArray(OreCenterShell[]::new);
        dirty |= controllers.remove(machine) != null;
        if (OrbitalMachineShell.spec(machine) != null)
            orbital = java.util.Arrays.stream(orbital).filter(s -> s.machine != machine).toArray(OrbitalMachineShell[]::new);
        if (factoryAttachments.length != 0 && isFactoryAttachment(machine))
            factoryAttachments = java.util.Arrays.stream(factoryAttachments).filter(s -> s != machine)
                    .toArray(WorkableMultiblockMachine[]::new);
        if (MeridianShell.ID.equals(machine.getDefinition().getId()))
            meridians = java.util.Arrays.stream(meridians).filter(s -> s.machine != machine).toArray(MeridianShell[]::new);
        if (AstrographShell.ID.equals(machine.getDefinition().getId()))
            charts = java.util.Arrays.stream(charts).filter(s -> s.machine != machine).toArray(AstrographShell[]::new);
        if (HarmonyShell.ID.equals(machine.getDefinition().getId()))
            eyes = java.util.Arrays.stream(eyes).filter(s -> s.machine != machine).toArray(HarmonyShell[]::new);
        if (machine instanceof ThroneHooks.Access)
            thrones = java.util.Arrays.stream(thrones).filter(s -> s.machine != machine).toArray(ThroneShell[]::new);
        if (GateShell.ID.equals(machine.getDefinition().getId()))
            gates = java.util.Arrays.stream(gates).filter(s -> s.machine != machine).toArray(GateShell[]::new);
        if (machine instanceof WeatherAnchorMachine)
            weatherAnchors = java.util.Arrays.stream(weatherAnchors).filter(s -> s.machine != machine).toArray(WeatherAnchorShell[]::new);
        if (machine instanceof InfinitySingularityCompressorMachine) {
            for (var shell : presses) if (shell.machine == machine) shell.remove(pressDirty);
            presses = java.util.Arrays.stream(presses).filter(s -> s.machine != machine).toArray(ImpulseShell[]::new);
        }
        if (machine instanceof CausalityTerminalMachine)
            terminals = java.util.Arrays.stream(terminals).filter(s -> s.machine != machine).toArray(CausalityShell[]::new);
        if (machine instanceof StellarVortexSpaceStationMachine)
            stations = java.util.Arrays.stream(stations).filter(s -> s.machine != machine).toArray(StellarShell[]::new);
        if (looms.length != 0 && CreateAggregation.ID.equals(machine.getDefinition().getId()))
            looms = java.util.Arrays.stream(looms).filter(s -> s.machine != machine).toArray(AggregationShell[]::new);
    }

    @SubscribeEvent
    public static void tickLevel(TickEvent.LevelTickEvent event) {
        if (event.level.isClientSide) return;
        var volumes = of(event.level);
        if (event.phase == TickEvent.Phase.START) volumes.update();
        else {
            long time = event.level.getGameTime();
            for (var shell : volumes.presses) shell.machine.updatePressClock(time);
            for (var shell : volumes.charts) shell.clock.sample(time);
            for (var shell : volumes.meridians) shell.clock.update(time);
            for (var shell : volumes.gates) shell.serverTick(time);
            for (var shell : volumes.thrones) shell.serverTick(time);
            if (ShellBridge.ENABLED && event.level instanceof net.minecraft.server.level.ServerLevel server) {
                volumes.views.begin();
                if (!volumes.controllers.isEmpty()) volumes.controllers.forEach((machine, entry) -> {
                    if (entry != null) volumes.views.collapse(machine, entry.placement(), entry.bounds());
                });
                volumes.views.finish(server, volumes);
            }
        }
    }

    // Client chunk eviction can skip the machine unload callback. Check every tracked owner, without
    // requesting chunks or creating block entities. Drop the old owner even if its position was reused.
    private void pruneDetachedOwners() {
        var owners = clientOwners.iterator();
        while (owners.hasNext()) {
            var machine = owners.next();
            var pos = machine.getPos();
            var chunk = machine.getLevel().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            var holder = machine.getHolder().self();
            if (chunk != null && !holder.isRemoved() && chunk.getBlockEntities().get(pos) == holder) continue;
            owners.remove();
            removeShell(machine);
        }
    }

    /** Returns only the sections that must rebuild their render meshes after the phase changes. */
    public long[] update() {
        if (!clientOwners.isEmpty()) pruneDetachedOwners();
        for (var shell : presses) shell.update(pressDirty);
        long[] pressSections = pressDirty.isEmpty() ? null : pressDirty.toLongArray();
        pressDirty.clear();
        for (var shell : meridians) shell.update();
        for (var shell : charts) shell.update();
        for (var shell : oreCenters) shell.update();
        for (var shell : fittings) shell.update();
        for (var shell : eyes) shell.update();
        for (var shell : gates) shell.update();
        for (var shell : weatherAnchors) shell.update();
        for (var shell : thrones) shell.update();
        for (var shell : orbital) shell.update();
        for (var shell : terminals) shell.update();
        for (var shell : looms) shell.update();
        for (var shell : stations) shell.update();
        controllers.replaceAll((machine, entry) -> {
            if (!machine.isFormed() || machine.getHolder().self().isRemoved()) {
                dirty |= entry != null;
                return null;
            }
            var facing = new Facing(machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped());
            if (entry != null && entry.facing.equals(facing)) return entry;
            dirty = true;
            return entry(machine, facing);
        });
        if (!dirty) return pressSections;
        dirty = false;
        var old = snapshot;
        // Entries are immutable after construction. Only overlapping ownership needs a separate union.
        var bounds = new ArrayList<AABB>();
        Entry first = null;
        for (Entry entry : controllers.values()) {
            if (entry == null) continue;
            if (first == null) first = entry;
            bounds.add(entry.bounds);
        }
        var solid = bounds.size() == 1 ? first.solid : new Long2ByteOpenHashMap();
        var hidden = bounds.size() == 1 ? first.hidden : new Long2ObjectOpenHashMap<Block>();
        if (bounds.size() > 1) {
            for (Entry entry : controllers.values()) {
                if (entry == null) continue;
                entry.solid.long2ByteEntrySet().fastForEach(e -> solid.mergeByte(e.getLongKey(), e.getByteValue(), (a,b) -> (byte) (a|b)));
                hidden.putAll(entry.hidden);
            }
        }
        snapshot = solid.isEmpty() ? null : new Snapshot(solid, hidden, bounds);
        var sections = pressSections == null ? new LongOpenHashSet() : new LongOpenHashSet(pressSections);
        if (old != null) old.hidden.long2ObjectEntrySet().fastForEach(e -> {
            if (hidden.get(e.getLongKey()) != e.getValue()) sections.add(section(e.getLongKey()));
        });
        hidden.long2ObjectEntrySet().fastForEach(e -> {
            if (old == null || old.hidden.get(e.getLongKey()) != e.getValue()) sections.add(section(e.getLongKey()));
        });
        return sections.toLongArray();
    }

    public boolean intersects(AABB box) {
        for (var shell : presses) if (shell.intersects(box)) return true;
        for (var shell : meridians) if (shell.intersects(box)) return true;
        for (var shell : charts) if (shell.intersects(box)) return true;
        for (var shell : oreCenters) if (shell.intersects(box)) return true;
        for (var shell : fittings) if (shell.intersects(box)) return true;
        for (var shell : eyes) if (shell.intersects(box)) return true;
        for (var shell : gates) if (shell.intersects(box)) return true;
        for (var shell : weatherAnchors) if (shell.intersects(box)) return true;
        for (var shell : thrones) if (shell.intersects(box)) return true;
        for (var shell : orbital) if (shell.intersects(box)) return true;
        for (var shell : terminals) if (shell.intersects(box)) return true;
        for (var shell : stations) if (shell.intersects(box)) return true;
        for (var shell : looms) if (shell.formed && shell.bounds.intersects(box)) return true;
        var index = snapshot;
        if (index == null) return false;
        for (var bounds : index.bounds) if (bounds.intersects(box)) return true;
        return false;
    }

    public boolean hidden(long pos, BlockState state) {
        var index = snapshot;
        if (index != null && index.hidden.get(pos) == state.getBlock()) return true;
        for (var shell : presses) if (shell.hidden(pos, state)) return true;
        return false;
    }

    Vec3 captureCenter(BlockPos cell, Vec3 position) {
        Vec3 nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var controller : controllers.entrySet()) {
            var machine = controller.getKey();
            var entry = controller.getValue();
            if (entry == null || !machine.isFormed() || machine.getHolder().self().isRemoved()) continue;
            var placement = entry.placement();
            var center = placement.center();
            double distance = center.distanceToSqr(position);
            if (distance < nearestDistance && Model.GEOMETRY.cavity().contains(placement.localCell(cell))) {
                nearest = center;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    /** Null means no model override; unrelated blocks and actual controller/hatches retain their own shape. */
    public VoxelShape collision(BlockPos pos, BlockState state) {
        return shape(pos, state, true);
    }

    public VoxelShape outline(BlockPos pos, BlockState state) {
        return shape(pos, state, false);
    }

    private VoxelShape shape(BlockPos pos, BlockState state, boolean includeModelInAir) {
        var index = snapshot;
        var activePresses = presses;
        // Air-only shells never override outlines or existing blocks.
        if (index == null && activePresses.length == 0 && !includeModelInAir) return null;
        int pressMask = -1;
        for (var shell : activePresses) {
            int candidate = shell.shape(pos, state, includeModelInAir);
            if (candidate >= 0) pressMask = Math.max(0, pressMask) | candidate;
        }
        if (pressMask >= 0 && !state.isAir()) return Masks.SHAPES[pressMask];
        var shells = looms;
        var sites = stations;
        var ct = terminals;
        var ore = meridians;
        var weather = weatherAnchors;
        var forges = thrones;
        var orbitals = orbital;
        if (index == null && shells.length == 0 && sites.length == 0 && ct.length == 0 && ore.length == 0 && charts.length == 0 && oreCenters.length == 0 && fittings.length == 0
                && eyes.length == 0 && gates.length == 0 && weather.length == 0 && forges.length == 0 && orbitals.length == 0 && pressMask < 0) return null;
        long key = index == null ? 0L : pos.asLong();
        if (index != null && index.hidden.get(key) == state.getBlock()) return Masks.SHAPES[Byte.toUnsignedInt(index.solid.get(key))];
        if (!includeModelInAir || !state.isAir()) return null;
        int mask = index == null ? 0 : Byte.toUnsignedInt(index.solid.get(key));
        mask |= Math.max(0, pressMask);
        // All air overlays contribute eight occupancy bits. No later union can change a full cell.
        mask = mergeMasks(mask, pos, shells, AggregationShell::mask);
        mask = mergeMasks(mask, pos, sites, StellarShell::mask);
        mask = mergeMasks(mask, pos, ct, CausalityShell::mask);
        mask = mergeMasks(mask, pos, ore, MeridianShell::mask);
        mask = mergeMasks(mask, pos, charts, AstrographShell::mask);
        mask = mergeMasks(mask, pos, oreCenters, OreCenterShell::mask);
        mask = mergeMasks(mask, pos, fittings, FittingShell::mask);
        mask = mergeMasks(mask, pos, eyes, HarmonyShell::mask);
        mask = mergeMasks(mask, pos, gates, GateShell::mask);
        mask = mergeMasks(mask, pos, weather, WeatherAnchorShell::mask);
        mask = mergeMasks(mask, pos, forges, ThroneShell::mask);
        mask = mergeMasks(mask, pos, orbitals, OrbitalMachineShell::mask);
        return mask == 0 ? null : Masks.SHAPES[mask];
    }

    private static <T> int mergeMasks(int mask, BlockPos pos, T[] shells,
                                      java.util.function.ToIntBiFunction<T, BlockPos> sample) {
        for (int i = 0; i < shells.length && mask != 0xff; i++) mask |= sample.applyAsInt(shells[i], pos);
        return mask;
    }

    private static Entry entry(MultiblockControllerMachine machine, Facing facing) {
        var p = DraconicModel.Placement.of(machine, facing.front, facing.up, facing.flipped);
        var solid = new Long2ByteOpenHashMap(DraconicVoxelModel.CELLS.size());
        var hidden = new Long2ObjectOpenHashMap<Block>(Model.GEOMETRY.hidden().size());
        int[] bitMap = new int[8];
        for (int b = 0; b < 8; b++) {
            int x = (b&1)*2-1, y = ((b>>1)&1)*2-1, z = (b>>2)*2-1;
            int a = p.x().getX()*x + p.y().getX()*y + p.z().getX()*z;
            int c = p.x().getY()*x + p.y().getY()*y + p.z().getY()*z;
            int d = p.x().getZ()*x + p.y().getZ()*y + p.z().getZ()*z;
            bitMap[b] = 1 << ((a+1)/2 | (c+1) | ((d+1)*2));
        }
        DraconicVoxelModel.CELLS.long2ByteEntrySet().fastForEach(e -> {
            long key = e.getLongKey();
            int mask = Byte.toUnsignedInt(e.getByteValue()), rotated = 0;
            for (int i = 0; i < 8; i++) if ((mask & (1<<i)) != 0) rotated |= bitMap[i];
            solid.put(p.pos(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key)), (byte) rotated);
        });
        for (var cell : Model.GEOMETRY.hidden()) hidden.put(p.pos(cell.x, cell.y, cell.z), cell.block);
        double size = 2 * DraconicModel.RADIUS;
        return new Entry(facing, p, solid, hidden, AABB.ofSize(p.center(), size, size, size));
    }

    private static long section(long pos) {
        return SectionPos.asLong(BlockPos.getX(pos)>>4, BlockPos.getY(pos)>>4, BlockPos.getZ(pos)>>4);
    }

    private static Geometry geometry() {
        var source = new ArrayList<SourceCell>();
        var cavity = new LongOpenHashSet();
        var dragon = block("gtlcore:dragon_strength_tritanium_casing");
        var hyper = block("gtlcore:hyper_mechanical_casing");
        var lamp = block("gtceu:red_lamp");
        try {
            int[] aisle = {0};
            StructureData.read(StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/draconic_collapse_core.pattern.gz"))
                    .forEachAisle(rows -> {
                        int z = 33 - aisle[0]++;
                        for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
                            // C, D and X retain their native rendering, including the controller and empty MK5 hatch pads.
                            char symbol = rows[y].charAt(x);
                            int localX = 33-x, localY = y-40;
                            long cell = BlockPos.asLong(localX, localY, z);
                            if (symbol == 'V') {
                                cavity.add(cell);
                            } else if (symbol == 'E') {
                                source.add(new SourceCell(localX, localY, z, lamp));
                            } else if ((symbol == 'A' || symbol == 'B') && !DraconicModel.nativeJoint(localX, localY, z)) {
                                source.add(new SourceCell(localX, localY, z, symbol == 'A' ? dragon : hyper));
                            }
                        }
                    });
        } catch (IOException e) { throw new UncheckedIOException(e); }
        return new Geometry(List.copyOf(source), cavity);
    }

    private static Block block(String id) { return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)); }

    private static VoxelShape[] shapes() {
        var shapes = new VoxelShape[256];
        shapes[0] = Shapes.empty();
        for (int mask = 1; mask < 256; mask++) {
            int bit = Integer.numberOfTrailingZeros(mask);
            double x = (bit & 1)*.5, y = (bit >> 1 & 1)*.5, z = (bit >> 2)*.5;
            shapes[mask] = Shapes.join(shapes[mask & (mask-1)], Shapes.box(x,y,z,x+.5,y+.5,z+.5), BooleanOp.OR);
        }
        return shapes;
    }
}

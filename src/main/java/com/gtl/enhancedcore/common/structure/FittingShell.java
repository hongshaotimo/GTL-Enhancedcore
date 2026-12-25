package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesVisual;
import com.gtl.enhancedcore.common.machine.FittingMotion;
import com.gtl.enhancedcore.common.machine.LargeFurnaceMachine;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.machine.NeutronY1Presentation;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/** Air-only contacts. No replacement of blocks, hatch faces, ray picks or saved world data. */
final class FittingShell {
    private enum Type { UHV, NANO, REACTOR, COLLIDER, ACTIVATOR, FACTORY }
    final WorkableMultiblockMachine machine;
    private final Type type;
    private final UhvLayout nativeModel;
    private final FactoryFittings rig;
    private volatile Frame frame;

    private FittingShell(WorkableMultiblockMachine machine, Type type, UhvLayout nativeModel) {
        this.machine = machine;
        this.type = type;
        this.nativeModel = nativeModel;
        this.rig = machine instanceof LargeFurnaceMachine ? FactoryFittings.LOCK
                : FactoryFittings.of(machine.getDefinition().getId());
    }

    static FittingShell create(MultiblockControllerMachine owner) {
        if (!(owner instanceof WorkableMultiblockMachine machine)) return null;
        var id = machine.getDefinition().getId();
        var nativeModel = UhvLayout.get(id);
        if (nativeModel != null) return new FittingShell(machine, Type.UHV, nativeModel);
        if (machine instanceof NanoForgeSeriesMachine) return null; // Per-stage NFS-1 authored contacts handle this machine.
        if (machine instanceof FittingMotion.Reactor) return new FittingShell(machine, Type.REACTOR, null);
        if (Spq4Presentation.target(id)) return new FittingShell(machine, Type.COLLIDER, null);
        if (NeutronActivatorY1.ID.equals(id)) return new FittingShell(machine, Type.ACTIVATOR, null);
        if (machine instanceof LargeFurnaceMachine || FactoryFittings.of(id) != null)
            return new FittingShell(machine, Type.FACTORY, null);
        return null;
    }

    private int stage() {
        return switch (type) {
            case FACTORY -> rig.stage(machine);
            case UHV -> UhvLayout.active(machine) == nativeModel && nativeModel.matches(machine) ? 1 : 0;
            case NANO -> ((NanoForgeSeriesMachine)machine).visualTier();
            case REACTOR -> ((FittingMotion.Reactor)machine).fusionVisualTier();
            case COLLIDER -> Spq4Presentation.selected(machine) && Spq4Presentation.of(machine) != null ? 1 : 0;
            case ACTIVATOR -> {
                var info = NeutronY1Presentation.of(machine);
                yield info != null && info.height() >= 4 && info.height() <= 200
                        && NeutronActivatorY1.enabled(machine) ? info.height() : 0;
            }
        };
    }

    private Placement placement() {
        return switch (type) {
            case FACTORY -> rig.placement(machine);
            case ACTIVATOR -> NeutronActivatorY1.placement(machine);
            case NANO -> Placement.ofPatternOrigin(machine);
            default -> Placement.patternAxes(machine);
        };
    }

    private String mesh(int stage) {
        return switch (type) {
            case FACTORY -> rig.mesh(machine.getDefinition().getId().getPath(), stage);
            case NANO -> "nano_forge_series_" + stage;
            case COLLIDER -> "super_particle_collider_spq4";
            case ACTIVATOR -> "neutron_activator_y1";
            default -> machine.getDefinition().getId().getPath();
        };
    }

    private double phase(long now) {
        return switch (type) {
            case FACTORY -> throw new IllegalStateException("Use the shared factory pose");
            case UHV -> nativeModel.moving(machine) ? UhvLayout.seconds(machine, 0) : 0;
            case NANO -> 0;
            case COLLIDER -> {
                var state = Spq4Presentation.of(machine);
                yield FittingMotion.collider(now, 0, state.start(), state.paid());
            }
            case ACTIVATOR -> NeutronY1Presentation.of(machine).shuttle(now, 0);
            case REACTOR -> ((FittingMotion.Reactor)machine).rotor(now, 0)
                    .turns(machine instanceof CompressedFusionSeriesVisual, now, 0);
        };
    }

    private static final class Probe {
        final FittingModel.Zone zone;
        long tick = Long.MIN_VALUE;
        boolean clear;
        Probe(FittingModel.Zone zone) { this.zone = zone; }

        // Only inspect a region if a collision query actually intersects its occupied surface.
        boolean clear(Level level, Placement place) {
            long now = level.getGameTime();
            if (now != tick) {
                clear = zone.clear(level, place);
                tick = now;
            }
            return clear;
        }
    }

    private record Part(FittingModel.Body body, Probe probe) {}
    private record Frame(Placement placement, int stage, int[] rotation, Part[] parts, Probe[] all,
                         boolean dynamic, double phase, float gain, ThroneSurface.Instance[] poses, AABB box) {
        Frame sample(double t, float gain) {
            var next = new ThroneSurface.Instance[parts.length];
            var lo = new Vector3f(Float.POSITIVE_INFINITY);
            var hi = new Vector3f(Float.NEGATIVE_INFINITY);
            boolean present = false;
            for (int i = 0; i < parts.length; ++i) {
                var posed = parts[i].body.pose(t, stage, gain);
                if (posed == null) continue;
                next[i] = posed;
                lo.min(posed.min());
                hi.max(posed.max());
                present = true;
            }
            AABB bounds = null;
            if (present) {
                var a = new Vector3f();
                var b = new Vector3f();
                placement.basis().transformAab(lo, hi, a, b);
                bounds = new AABB(a.x,a.y,a.z,b.x,b.y,b.z).move(placement.center()).inflate(.001);
            }
            return new Frame(placement, stage, rotation, parts, all, dynamic, t, gain, next, bounds);
        }
    }

    private Frame layout(int stage, Placement site) {
        var model = FittingModel.forMesh(mesh(stage));
        var parts = new ArrayList<Part>();
        var checks = new ArrayList<Probe>();
        boolean dynamic = false;
        for (var zone : model.zones) {
            if (zone.stage() > stage) continue;
            var probe = new Probe(zone);
            if (type == Type.REACTOR) checks.add(probe); // cumulative clearance for a single rotor
            for (var body : zone.bodies()) {
                parts.add(new Part(body, probe));
                if (body.stationary == null) dynamic = true;
            }
        }
        return new Frame(site, stage, site.halfCellRotation(), parts.toArray(Part[]::new),
                checks.toArray(Probe[]::new), dynamic, Double.NaN, 0, null, null);
    }

    void update() {
        int stage = machine.isFormed() && !machine.getHolder().self().isRemoved() ? stage() : 0;
        if (stage == 0) { frame = null; return; }
        var site = placement();
        if (site == null) { frame = null; return; }
        var previous = frame;
        if (previous == null || previous.stage != stage || !previous.placement.equals(site))
            previous = layout(stage, site);
        long tick = machine.getLevel().getGameTime();
        var motion = previous.dynamic && type == Type.FACTORY ? rig.travel(machine, tick) : null;
        double t = motion != null ? motion.phase() : previous.dynamic ? phase(tick) : 0;
        float gain = motion == null ? 1f : motion.gain();
        if (t != previous.phase || gain != previous.gain) frame = previous.sample(t, gain);
    }

    boolean intersects(AABB bounds) {
        var f = frame;
        return f != null && f.box != null && f.box.intersects(bounds) && machine.isFormed();
    }

    int mask(BlockPos pos) {
        var f = frame;
        if (f == null || f.box == null || !f.box.contains(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5)
                || !machine.isFormed()) return 0;
        long cell = f.placement.localCell(pos);
        int x = BlockPos.getX(cell), y = BlockPos.getY(cell), z = BlockPos.getZ(cell), mask = 0;
        for (int i = 0; i < f.poses.length && mask != 255; ++i) {
            var body = f.poses[i];
            if (body == null) continue;
            int bits = body.mask(x, y, z);
            if (bits == 0 || !f.parts[i].probe.clear(machine.getLevel(), f.placement)) continue;
            mask |= bits;
        }
        if (mask != 0) for (var probe : f.all) if (!probe.clear(machine.getLevel(), f.placement)) return 0;
        return f.rotation[mask];
    }
}

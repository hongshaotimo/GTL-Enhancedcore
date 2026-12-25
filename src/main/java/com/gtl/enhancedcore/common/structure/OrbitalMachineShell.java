package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import net.minecraft.resources.ResourceLocation;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/** Shared immutable sparse CTV1; each formed machine stores only its orientation and bounds. */
public final class OrbitalMachineShell {
    public enum Spec {
        STRIPPER("star_core_stripper", -111, -34, 61.5f, 61.5f, 122.5f, 36.5f, 36.5f, 486, 17059),
        DRAGON("dragon_field_proliferation_core", -5, -53, 126.5f, 125.5f, 107.5f, 59.5f, 60.5f, 556, 20585),
        FUSION("stellar_confinement_fusion_reactor", -10, -62, 106.5f, 106.5f, 102.5f, 62.5f, 62.5f, 484, 20918),
        FACTORY("universal_joint_factory", -15, -24, 24.5f, 24.5f, 30.5f, 24.5f, 24.5f, 128, 3446),
        BOILER("dimensionally_transcendent_steam_boiler", 0, 0, 42.5f, 42.5f, 62.5f, 68.5f, 0.5f, 186, 2926),
        FISSION("fission_reactor", 0, 0, 8.5f, 8.5f, 12.5f, 10.5f, 2.5f, 16, 106),
        SAMPLER("large_fragment_world_collection_machine", 0, 0, 6.5f, 6.5f, 12.25f, 8.5f, 0.5f, 0, 0),
        GREENHOUSE("large_greenhouse", 0, 0, 8.5f, 8.5f, 8.5f, 12.5f, 3.5f, 4, 58),
        CHEMICAL("chemical_plant", 0, 0, 9.5f, 9.5f, 12.5f, 11.5f, 2.5f, 11, 68);

        public static final java.util.List<Spec> ALL = java.util.List.of(values());
        /** Asset path and machine registration use different namespaces for foreign replacements. */
        public final ResourceLocation id;
        public final ResourceLocation machineId;
        private final int up, front, pages, cells;
        private final float x0, x1, y1, z0, z1;
        public volatile boolean clientReady;
        private Int2ObjectOpenHashMap<byte[]> geometry;

        Spec(String name, int up, int front, float x0, float x1, float y1, float z0, float z1, int pages, int cells) {
            this.id = GTLEnhancedcore.id(name);
            this.machineId = switch (name) {
                case "dimensionally_transcendent_steam_boiler", "fission_reactor",
                        "large_fragment_world_collection_machine", "large_greenhouse",
                        "chemical_plant" -> new ResourceLocation("gtceu", name);
                default -> id;
            };
            this.up = up; this.front = front; this.pages = pages; this.cells = cells;
            this.x0 = x0; this.x1 = x1; this.y1 = y1; this.z0 = z0; this.z1 = z1;
        }
        public boolean appliesTo(MultiblockControllerMachine machine) {
            return supportsShellView() || StructurePatterns.usesReplacement(machine.getDefinition());
        }
        public boolean supportsShellView() {
            // shell_view v1 already has four ORBITAL variants. Keep this replacement
            // on tracked controllers rather than extending the network protocol.
            return this != BOILER && this != FISSION && this != SAMPLER && this != GREENHOUSE && this != CHEMICAL;
        }
        public DraconicModel.Placement placement(MultiblockControllerMachine machine) {
            return DraconicModel.Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(), machine.isFlipped(), up, front);
        }
        public AABB bounds(DraconicModel.Placement place) {
            var lo = new Vector3f(); var hi = new Vector3f();
            place.basis().scale(-1,1,-1).transformAab(new Vector3f(-x0, supportsShellView() ? -.5f : -1.5f, -z0), new Vector3f(x1,y1,z1), lo, hi);
            return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(place.center());
        }
        private synchronized Int2ObjectOpenHashMap<byte[]> geometry() {
            if (geometry == null) geometry = this == SAMPLER ? new Int2ObjectOpenHashMap<>() : load(this);
            return geometry;
        }
    }

    private static final java.util.Map<ResourceLocation, Spec> SPECS = Spec.ALL.stream()
            .collect(java.util.stream.Collectors.toUnmodifiableMap(s -> s.machineId, s -> s));
    static Spec spec(MultiblockControllerMachine machine) { return SPECS.get(machine.getDefinition().getId()); }
    public record Layout(DraconicModel.Placement placement, Matrix4f glbBasis, AABB bounds, int[] masks,
                         Int2ObjectOpenHashMap<byte[]> pages) {}
    public final MultiblockControllerMachine machine;
    public final Spec spec;
    private volatile Layout layout;
    public final Animation animation;
    private final MovingShell moving;

    OrbitalMachineShell(MultiblockControllerMachine machine, Spec spec) {
        this.machine = machine;
        this.spec = spec;
        animation = new Animation(spec);
        moving = switch (spec) {
            case STRIPPER -> new MovingShell(MovingShell.Model.STRIPPER);
            case FACTORY -> new MovingShell(MovingShell.Model.JOINT);
            case FUSION -> new MovingShell(MovingShell.Model.FUSION);
            case DRAGON -> new MovingShell(MovingShell.Model.DRAGON);
            default -> null;
        };
    }
    public Layout layout() { return layout; }
    public boolean factoryRunning() { return animation.factoryRunning(); }
    public void resetFissionAnimation() { if (spec == Spec.FISSION) animation.reset(); }
    public float boilerGain() { return animation.boilerGain(); }
    public float frame(boolean working, boolean idle, long tick, float partial) {
        return animation.frame(working, idle, tick, partial);
    }

    /** No machine reference: the same inertial clock can continue across a tracking boundary. */
    public static final class Animation {
        enum Drive { DIRECT, ALWAYS, BRIDGED, INERTIAL, PHASE_GATE }
        private final Drive drive;
        private long visualStart = Long.MIN_VALUE, lastWorking = Long.MIN_VALUE;
        public Animation(Spec spec) {
            this(switch (spec) {
                case STRIPPER -> Drive.DIRECT;
                case DRAGON -> Drive.ALWAYS;
                case FUSION -> Drive.BRIDGED;
                case FISSION, SAMPLER, GREENHOUSE, CHEMICAL -> Drive.DIRECT;
                case FACTORY -> Drive.INERTIAL;
                case BOILER -> Drive.PHASE_GATE;
            });
        }
        Animation(Drive drive) { this.drive = drive; }
        public void copyFrom(Animation source) {
            if (drive != source.drive) return;
            visualStart = source.visualStart; lastWorking = source.lastWorking;
            factoryTime = source.factoryTime; factoryPosition = source.factoryPosition;
            factorySpeed = source.factorySpeed;
            boilerTime = source.boilerTime;
            boilerPhase = source.boilerPhase;
            boilerGain = source.boilerGain;
        }
        private void reset() {
            factoryTime = Double.NaN; factoryPosition = factorySpeed = 0.;
            boilerTime = Double.NaN; boilerPhase = boilerGain = 0.;
            visualStart = lastWorking = Long.MIN_VALUE;
        }
        // UJ-2. Advance through short IDLE gaps, coast down on stop, hold at the resulting pose.
        private double factoryTime=Double.NaN, factoryPosition, factorySpeed;
        public boolean factoryRunning() { return factorySpeed>0.; }
        private float factoryFrame(boolean working, boolean idle, long tick, float partial) {
            double now=tick+partial;
            if (!Double.isFinite(factoryTime) || now < factoryTime-1.) {
                factoryTime=now; factorySpeed=0.; factoryPosition=0.; lastWorking=Long.MIN_VALUE;
            }
            if (working) lastWorking=tick;
            boolean run=working || idle && lastWorking!=Long.MIN_VALUE && tick>=lastWorking && tick-lastWorking<=4;
            double dt=Math.max(0.,now-factoryTime);
            factoryTime=Math.max(factoryTime,now);
            double target=run?1.:0., a=run?.18:.105;
            double ramp=Math.min(dt,Math.abs(target-factorySpeed)/a);
            double next=factorySpeed+Math.copySign(a*ramp,target-factorySpeed);
            if (Math.abs(next-target)<1e-8) next=target;
            factoryPosition=(factoryPosition+1.2*((factorySpeed+next)*.5*ramp+next*(dt-ramp)))%192.;
            factorySpeed=next;
            return (float)factoryPosition%192f;
        }

        // X2R. These fields belong to this shell's visual clock, not to recipe progress.
        private double boilerTime = Double.NaN, boilerPhase, boilerGain;
        private float boilerGain() { return (float) boilerGain; }
        private float boilerFrame(boolean working, boolean idle, long tick, float partial) {
            double now = tick + (double) partial;
            if (!Double.isFinite(boilerTime) || now < boilerTime - 1.0) {
                boilerTime = now;
                boilerPhase = boilerGain = 0.0;
                lastWorking = Long.MIN_VALUE;
            }
            if (working) lastWorking = tick;
            boolean active = working || idle && lastWorking != Long.MIN_VALUE
                    && tick >= lastWorking && tick - lastWorking <= 3;
            double dt = Math.max(0.0, now - boilerTime);
            boilerTime = Math.max(boilerTime, now);
            boilerGain = active ? Math.min(1.0, boilerGain + dt / 4.0)
                    : Math.max(0.0, boilerGain - dt / 8.0);
            boilerPhase = boilerGain > 0.0 ? (boilerPhase + 1.2 * dt) % 192.0 : 0.0;
            return Math.min((float) boilerPhase, Math.nextDown(192.0f));
        }

        /** A short IDLE boundary between SF-1 batches must not restart the 160-tick loop. */
        public float frame(boolean working, boolean betweenBatches, long tick, float partial) {
            if (drive == Drive.PHASE_GATE) return boilerFrame(working, betweenBatches, tick, partial);
            // DF-3: formed field remains continuous across sub-tick recipes and idle gaps.
            if (drive == Drive.INERTIAL) return factoryFrame(working,betweenBatches,tick,partial);
            if (drive == Drive.ALWAYS) return ((Math.floorMod(tick, 160L) + partial) * 1.2f) % 192f;
            if (working) lastWorking = tick;
            else if (drive != Drive.BRIDGED || !betweenBatches || lastWorking == Long.MIN_VALUE
                    || tick < lastWorking || tick - lastWorking > 3) {
                visualStart = lastWorking = Long.MIN_VALUE;
                return -1;
            }
            if (visualStart == Long.MIN_VALUE || tick < visualStart) visualStart = tick;
            return ((tick - visualStart) % 160 + partial) * 1.2f % 192f;
        }
    }

    void update() {
        if (!spec.appliesTo(machine) || !machine.isFormed() || machine.getHolder().self().isRemoved()
                || (machine.getLevel().isClientSide && !spec.clientReady)) {
            layout = null; animation.reset();
            return;
        }
        if (moving != null) {
            var logic = spec != Spec.DRAGON && machine instanceof WorkableMultiblockMachine w ? w.getRecipeLogic() : null;
            boolean enabled = logic != null && logic.isWorkingEnabled();
            float pose = frame(enabled && logic.isWorking(), enabled && logic.getStatus() == RecipeLogic.Status.IDLE,
                    machine.getLevel().getGameTime(), 0);
            moving.update(Math.max(0, pose));
        }
        var place = spec.placement(machine);
        if (layout != null && layout.placement.equals(place)) return;
        var pages = spec.geometry();
        if (pages.isEmpty() && spec != Spec.SAMPLER) return;
        var basis = place.basis();
        int[] masks = new int[256];
        var dir = new Vector3f();
        for (int i = 0; i < 8; i++) {
            basis.transformDirection((i&1)*2-1,(i&2)-1,(i>>2)*2-1,dir);
            masks[1<<i] = 1 << ((dir.x>0?1:0) | (dir.y>0?2:0) | (dir.z>0?4:0));
        }
        for (int i=3; i<256; i++) masks[i] = masks[i&(i-1)] | masks[Integer.lowestOneBit(i)];
        layout = new Layout(place,basis.scale(-1,1,-1),spec.bounds(place),masks,pages);
    }

    boolean intersects(AABB box) {
        var l = layout;
        if (l == null || l.pages.isEmpty() || !machine.isFormed() || !l.bounds.intersects(box)) return false;
        if (box.getXsize()>32 || box.getYsize()>32 || box.getZsize()>32) return true;
        long a=l.placement.localCell(BlockPos.containing(box.minX,box.minY,box.minZ));
        long b=l.placement.localCell(BlockPos.containing(box.maxX,box.maxY,box.maxZ));
        if (moving != null && moving.overlaps(a, b)) return true;
        for (int x=Math.min(BlockPos.getX(a),BlockPos.getX(b))>>3; x<=Math.max(BlockPos.getX(a),BlockPos.getX(b))>>3; x++)
            for (int y=Math.min(BlockPos.getY(a),BlockPos.getY(b))>>3; y<=Math.max(BlockPos.getY(a),BlockPos.getY(b))>>3; y++)
                for (int z=Math.min(BlockPos.getZ(a),BlockPos.getZ(b))>>3; z<=Math.max(BlockPos.getZ(a),BlockPos.getZ(b))>>3; z++)
                    if (l.pages.containsKey(key(x,y,z))) return true;
        return false;
    }

    int mask(BlockPos pos) {
        var l = layout;
        if (l == null || !machine.isFormed() || !l.bounds.contains(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)) return 0;
        long cell = l.placement.localCell(pos);
        int x=BlockPos.getX(cell),y=BlockPos.getY(cell),z=BlockPos.getZ(cell);
        byte[] page=l.pages.get(key(x>>3,y>>3,z>>3));
        int fixed = page == null ? 0 : page[((x&7)<<6)|((y&7)<<3)|(z&7)] & 255;
        return l.masks[moving == null ? fixed : moving.merge(fixed, x, y, z)];
    }

    private static int key(int x,int y,int z) { return (x&255)<<16 | (y&255)<<8 | z&255; }

    private static Int2ObjectOpenHashMap<byte[]> load(Spec spec) {
        String PATH = "/data/gtl_enhancedcore/collision/" + spec.id.getPath() + ".bin.gz";
        try (var src = OrbitalMachineShell.class.getResourceAsStream(PATH)) {
            if (src == null) throw new IOException("Missing " + PATH);
            try (var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(src)))) {
                if (in.readInt()!=0x43545631 || in.readUnsignedShort()!=spec.pages) throw new IOException("Invalid CTV1 header");
                var pages=new Int2ObjectOpenHashMap<byte[]>(spec.pages);
                int cells=0;
                for (int i=0;i<spec.pages;i++) {
                    int key=key(in.readByte(),in.readByte(),in.readByte());
                    var page=new byte[512]; in.readFully(page);
                    if (pages.put(key,page)!=null) throw new IOException("Duplicate CTV1 page");
                    for (byte cell:page) if (cell!=0) cells++;
                }
                if (cells!=spec.cells || in.read()!=-1) throw new IOException("Invalid CTV1 cell inventory");
                return pages;
            }
        } catch (IOException e) {
            GTLEnhancedcore.LOGGER.error("Could not load orbital collision {}", PATH, e);
            return new Int2ObjectOpenHashMap<>();
        }
    }
}

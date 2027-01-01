package com.gtl.enhancedcore.common.detection;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gtl.enhancedcore.common.builddesk.DeskAccess;
import com.gtl.enhancedcore.common.structure.FormedFacing;
import com.gtl.enhancedcore.mixin.gtlcore.TerminalDismantlePatternAccessor;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** GT local coordinates, including grouped repeated aisles. Only the pure sparse index is built off-thread. */
public final class DeskGeometry {
    public final ServerLevel level;
    public final IMultiController controller;
    public final BlockPos origin;
    public final Direction front, up;
    public final boolean flip, formed;
    private final boolean controllerFlip;
    public final int tier;
    public final TerminalBuildPatternAccessor access;
    private final BlockPattern source;
    private final CensusTierTarget tierTarget;
    private final TraceabilityPredicate[][][] traces;
    private final CompletableFuture<CensusPlan> index;
    private final int[] order, repetitions;
    private final int cx, cy, depth;
    private final BlockPos dx,dy,dz;
    private final CensusRoles roles = new CensusRoles();
    private final it.unimi.dsi.fastutil.longs.Long2ObjectMap<BlockPos> surveyed =
            new it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap<>();

    /** Never run a native pattern recheck through chunks that unloaded since the early slices. */
    public BlockPos firstUnloaded() {
        for (var at : surveyed.values()) if (!DeskAccess.loaded(level,at)) return at;
        return null;
    }

    private void remember(BlockPos pos) {
        surveyed.putIfAbsent(ChunkPos.asLong(pos.getX() >> 4,pos.getZ() >> 4),pos);
    }

    private void survey(BlockPos pos) {
        remember(pos);
        if ((pos.getX() & 15)==0) remember(pos.west());
        if ((pos.getX() & 15)==15) remember(pos.east());
        if ((pos.getZ() & 15)==0) remember(pos.north());
        if ((pos.getZ() & 15)==15) remember(pos.south());
    }

    public DeskGeometry(IMultiController c,int requested) { this(c,requested,null); }

    /** Exact axes and the actual matched group counts survive invalidation during a paid coil exchange. */
    public CompoundTag snapshot() {
        var tag=new CompoundTag();
        tag.putIntArray("repetitions",repetitions.clone());
        tag.putInt("depth",depth);
        tag.putInt("tier",tier);
        tag.putInt("unlocked",tierTarget==null?-1:tierTarget.unlocked());
        tag.putString("front",front.getName());
        tag.putString("up",up.getName());
        tag.putBoolean("flip",flip);
        return tag;
    }

    public DeskGeometry(IMultiController c,int requested,CompoundTag prior) {
        this(c, requested, prior, null);
    }

    public DeskGeometry(IMultiController c,int requested,CompoundTag prior,Boolean buildFlip) {
        controller = c;
        origin = c.self().getPos().immutable();
        level = (ServerLevel)c.self().getLevel();
        formed = c.isFormed();
        up = c.self().getUpwardsFacing();
        controllerFlip = c.self().isFlipped();
        // Keep an interrupted exchange on its own recorded axis, even after the first coil
        // invalidated a directionless machine. Never reuse an old facing on a fresh build.
        if (formed) {
            front = FormedFacing.terminalMatch(c.self());
            if (front == null) throw new IllegalArgumentException("Missing committed orientation");
        } else if (prior != null && !c.self().hasFrontFacing()) {
            front = Direction.byName(prior.getString("front"));
            if (front == null || !front.getAxis().isHorizontal()) throw new IllegalArgumentException("Invalid saved front");
        } else if (buildFlip != null) {
            // Configured and ordinary terminal builds use the same QS-1 footing witnesses.
            front = com.gtl.enhancedcore.common.structure.Syphon1Site.terminalFacing(c.self(), buildFlip);
            if (front == null) throw new IllegalArgumentException("Unconfirmed build direction");
        } else front = c.self().getFrontFacing();
        flip = formed || buildFlip == null ? controllerFlip : buildFlip;
        source = c.getPattern();
        tierTarget = CensusTierTarget.of(c);
        tier = tierTarget == null ? -1 : formed ? tierTarget.active()
                : prior==null ? tierTarget.unlocked() : prior.getInt("tier");
        if (tierTarget!=null && (tier<tierTarget.layout().getMinTier() || tier>tierTarget.unlocked()))
            throw new IllegalArgumentException("Unavailable structure tier");
        var actual = tierTarget == null ? source : tierTarget.layout().getPattern();
        var advanced = actual instanceof AdvancedBlockPattern a ? a : AdvancedBlockPattern.getAdvancedBlockPattern(actual);
        access = (TerminalBuildPatternAccessor)advanced;
        var g = (TerminalDismantlePatternAccessor)advanced;
        traces = g.enhancedcore$matches();
        int[] center = g.enhancedcore$center();
        cx = center[0]; cy = center[1];
        int[] reps = formed ? c.getMultiblockState().getMatchContext().get("gtlcore:matched_repetitions") : null;
        boolean matched = reps != null && reps.length==g.enhancedcore$repetitions().length && tierTarget==null;
        if (prior!=null && !formed) {
            reps=prior.getIntArray("repetitions");
            int[][] ranges=g.enhancedcore$repetitions();
            if (reps.length!=ranges.length) throw new IllegalArgumentException("Changed group count");
            for (int i=0;i<reps.length;i++)
                if (reps[i]<ranges[i][0] || reps[i]>ranges[i][1]) throw new IllegalArgumentException("Changed repeat range");
        } else if (!matched) {
            if (formed && tierTarget==null && Arrays.stream(g.enhancedcore$repetitions()).anyMatch(r->r[0]!=r[1]))
                throw new IllegalArgumentException("No confirmed repeat count");
            reps = access.enhanced$repetitions(tierTarget==null ? requested : 1);
        }
        repetitions=reps.clone();
        order = access.enhanced$groups().sliceOrder(repetitions);
        depth = matched ? -c.getMultiblockState().getMatchContext().getInt("gtlcore:matched_min_z")
                : prior!=null && !formed ? prior.getInt("depth") : access.enhanced$controllerDepth(order);
        if (prior!=null && !snapshot().equals(prior)) throw new IllegalArgumentException("Changed layout");
        if (depth<0 || depth>=order.length || !traces[order[depth]][cy][cx].isController)
            throw new IllegalArgumentException("No controller at the supplied anchor");
        dx = g.enhancedcore$offset(1,0,0,front,up,flip);
        dy = g.enhancedcore$offset(0,1,0,front,up,flip);
        dz = g.enhancedcore$offset(0,0,1,front,up,flip);
        if (tierTarget!=null) {
            var stages = new CensusTierTarget(tierTarget.trait(),tierTarget.layout(),0,tier,tier,false);
            index = CensusPlan.tier(stages,traces);
        } else if ((long)traces.length*traces[0].length*traces[0][0].length > 16384)
            index = CensusPlan.request(traces);
        else index = CompletableFuture.completedFuture(CensusPlan.build(traces));
    }

    public boolean same() {
        if (tierTarget==null && controller.isFormed()) {
            var context=controller.getMultiblockState().getMatchContext();
            int[] counts=context.get("gtlcore:matched_repetitions");
            if (counts!=null && (!Arrays.equals(repetitions,counts)
                    || depth!=-context.getInt("gtlcore:matched_min_z"))) return false;
        }
        return ((!controller.isFormed() && !controller.self().hasFrontFacing())
                || FormedFacing.terminalMatch(controller.self())==front) && controller.self().getUpwardsFacing()==up
                && controller.self().isFlipped()==controllerFlip && (tierTarget == null ? controller.getPattern()==source
                : controller instanceof IStructureTierMachine m && m.getStructureTierTrait()==tierTarget.trait()
                && tierTarget.trait().getUnlockedTier()==tierTarget.unlocked()
                && tierTarget.trait().getStructureTier()==tierTarget.rawActive());
    }

    public net.minecraft.network.chat.Component ruleName(com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate rule) {
        return roles.label(rule).display();
    }

    public int roles(Block block) { return roles.roles(block); }
    public int slices() { return order.length; }
    public Direction worldFace(int local) {
        var axis = switch (local/2) { case 0 -> dx; case 1 -> dy; default -> dz; };
        var d = Direction.fromDelta(axis.getX(),axis.getY(),axis.getZ());
        return local%2==0 ? d : d.getOpposite();
    }
    public int localFace(Direction face) {
        for (int i=0;i<6;i++) if (worldFace(i)==face) return i;
        return 0;
    }

    public BlockPos world(BlockPos local) {
        int x=local.getX(), y=local.getY(), z=local.getZ();
        return origin.offset(x*dx.getX()+y*dy.getX()+z*dz.getX(), x*dx.getY()+y*dy.getY()+z*dz.getY(),
                x*dx.getZ()+y*dy.getZ()+z*dz.getZ());
    }

    public Direction outward(BlockPos local) {
        for (Direction d : new Direction[]{front,front.getOpposite(),Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST,Direction.UP,Direction.DOWN}) {
            int n=localFace(d);
            var test=local.relative(Direction.values()[new int[]{5,4,1,0,3,2}[n]]);
            int x=test.getX()+cx,y=test.getY()+cy,z=test.getZ()+depth;
            if (x<0 || y<0 || z<0 || z>=order.length || y>=traces[0].length || x>=traces[0][0].length) return d;
            var cell=traces[order[z]][y][x];
            if (cell==null || cell.isAny() || cell.isAir()) return d;
        }
        return front;
    }

    public boolean shared(BlockPos pos) {
        var members=MultiblockWorldSavedData.getOrCreate(level).chunkPosMapping.get(new ChunkPos(pos));
        if (members!=null) for (var state:List.copyOf(members))
            if (!state.controllerPos.equals(origin) && state.isPosInCache(pos)) return true;
        return false;
    }

    @FunctionalInterface public interface Visitor {
        boolean cell(int slice,BlockPos local,BlockPos pos,TraceabilityPredicate trace);
    }

    public final class Cursor {
        private int slice,span,flat=-1;
        public int progress() { return 100*slice/order.length; }
        public boolean step(Visitor visitor) {
            if (!index.isDone()) return false;
            var plan = index.join();
            if (plan==null) throw new IllegalStateException("No sparse layout");
            long stop=System.nanoTime()+3_000_000;
            int count=0;
            while (slice<order.length) {
                int aisle=order[slice];
                var ranges=plan.spans[aisle];
                if (span>=ranges.length) { slice++; span=0; flat=-1; continue; }
                if (flat<0) flat=ranges[span];
                int x=flat%plan.width,y=flat/plan.width;
                var local=new BlockPos(x-cx,y-cy,slice-depth);
                if (++flat==ranges[span+1]) { span+=2; flat=-1; }
                var pos=world(local);
                survey(pos);
                if (!visitor.cell(slice,local,pos,traces[aisle][y][x])) return true;
                if (++count>=8192 || (count%64==0 && System.nanoTime()>=stop)) return false;
            }
            return true;
        }
    }

    /** Shadow only the single candidate being evaluated. Native multi-cell match context and counter identity survive. */
    public final class Probe extends MultiblockState {
        private BlockState virtual;
        private BlockEntity entity;
        private int layer=-1;
        private final Set<com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate> rules =
                Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate> layers =
                Collections.newSetFromMap(new IdentityHashMap<>());
        public String problem;
        public BlockPos first;
        private final java.util.function.Function<BlockPos,BlockState> neighbors;
        public Probe() { this(at->null); }
        public Probe(java.util.function.Function<BlockPos,BlockState> neighbors) {
            super(DeskGeometry.this.level,origin);
            this.neighbors=neighbors;
            clean();
            setNeededFlip(flip);
        }
        public boolean match(int slice,BlockPos pos,TraceabilityPredicate trace,BlockState proposed) {
            if (slice!=layer) { endLayer(); layer=slice; }
            rules.addAll(trace.limited);
            layers.addAll(trace.limited);
            if (!update(pos,trace)) return false;
            virtual=proposed;
            try {
                if (proposed!=null && proposed.hasBlockEntity() && proposed.getBlock() instanceof EntityBlock b)
                    entity=b.newBlockEntity(pos,proposed);
                setError(null);
                return trace.test(this);
            } finally { virtual=null; entity=null; }
        }

        private void endLayer() {
            for (var rule:layers) {
                int count=getLayerCount().getOrDefault(rule,0);
                if (problem==null && (count<rule.minLayerCount || rule.maxLayerCount>=0 && count>rule.maxLayerCount)) {
                    problem="layer_limit"; first=getPos();
                }
            }
            getLayerCount().clear(); layers.clear();
        }
        public String finish() {
            endLayer();
            for (var rule:rules) {
                int count=getGlobalCount().getOrDefault(rule,0);
                if (problem==null && (count<rule.minCount || rule.maxCount>=0 && count>rule.maxCount)) {
                    problem=count<rule.minCount?"minimum":"maximum"; first=getPos();
                }
            }
            return problem;
        }
        @Override public BlockState getBlockState() { return virtual==null?super.getBlockState():virtual; }
        @Override public BlockEntity getTileEntity() { return virtual==null?super.getTileEntity():entity; }
        @Override public BlockState getOffsetState(Direction d) {
            var pos=getPos().relative(d);
            if (!DeskAccess.loaded(level,pos)) {
                if (problem==null) { problem="unloaded"; first=pos; }
                return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            }
            var shadow=neighbors.apply(pos);
            return shadow==null?level.getBlockState(pos):shadow;
        }
    }
}

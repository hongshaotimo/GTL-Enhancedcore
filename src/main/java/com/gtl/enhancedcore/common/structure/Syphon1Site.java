package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtladd.gtladditions.api.machine.logic.concurrent.ConcurrentProcess;
import com.gtladd.gtladditions.api.machine.logic.concurrent.ConcurrentRecipeEngine;
import com.gtladd.gtladditions.api.machine.logic.concurrent.IConcurrentRecipeLogic;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.locks.Lock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.gtlcore.gtlcore.common.data.GTLMaterials;
import org.joml.Vector3f;

public final class Syphon1Site {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "quantum_syphon_matrix");
    public final WorkableMultiblockMachine machine;
    public DraconicModel.Placement site;
    public AABB bounds;
    private Direction front;
    private Direction up;
    private boolean flipped;
    private boolean sent;
    private boolean formed;
    private long last = Long.MIN_VALUE;
    private long received = Long.MIN_VALUE;
    private ShellImage.Motion info = ShellImage.Motion.STILL;
    private final Syphon1Clock clock = new Syphon1Clock();
    private static final Direction[] NATIVE_ORDER = {Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST};
    private static final int[] ANCHOR_X = {-19, 14};
    private static final int ANCHOR_Z = -59;
    private static final ResourceLocation FOOTING = new ResourceLocation("gtlcore", "naquadah_alloy_casing");
    private GTRecipe classified;
    private int recipeFluid;
    private int shownFluid;

    Syphon1Site(WorkableMultiblockMachine m) {
        this.machine = m;
        if (!m.getLevel().isClientSide) {
            Syphon1Collider.warm();
        }
    }

    public static boolean matches(WorkableMultiblockMachine m) {
        if (!ID.equals(m.getDefinition().getId()) || !MachineOverrideConfig.current().replaceOriginalStructures()) {
            return false;
        }
        BlockPattern p = m.getPattern();
        if (p == null || p.aisleRepetitions.length != 109) {
            return false;
        }
        BlockPatternAccessor accessor = (BlockPatternAccessor) (Object) p;
        int[] c = accessor.enhanced$getCenterOffset();
        TraceabilityPredicate[][][] a = accessor.gtlEnhancedcore$getBlockMatches();
        return c[0] == 60 && c[1] == 2 && c[2] == 107 && a.length == 109 && a[0].length == 94 && a[0][0].length == 121;
    }

    public Direction facing() {
        return this.front;
    }

    public Direction upwards() {
        return this.up;
    }

    public boolean mirrored() {
        return this.flipped;
    }

    public static boolean isCurrent(MultiblockControllerMachine m) {
        return m instanceof WorkableMultiblockMachine w && matches(w);
    }

    public static Direction matchedFacing(MultiblockControllerMachine m) {
        if (m.hasFrontFacing()) {
            return m.getFrontFacing();
        }
        Lock l = m.getPatternLock();
        if (!l.tryLock()) {
            return null;
        }
        try {
            if (!m.isFormed()) {
                return null;
            }
            MultiblockState state = m.getMultiblockState();
            LongOpenHashSet cache = state.cache;
            if (cache == null || state.hasError()) {
                return null;
            }
            Direction chosen = null;
            for (Direction facing : NATIVE_ORDER) {
                DraconicModel.Placement p = Syphon1Site.placement(m, facing, m.getUpwardsFacing(), m.isFlipped());
                if (!cache.contains(p.pos(ANCHOR_X[0], 0, ANCHOR_Z)) || !cache.contains(p.pos(ANCHOR_X[1], 0, ANCHOR_Z))) continue;
                if (chosen != null) {
                    return null;
                }
                chosen = facing;
            }
            return chosen;
        }
        finally {
            l.unlock();
        }
    }

    /** Keep a uniquely identified partial build. Refuse incomplete or conflicting witnesses. */
    public static Direction terminalFacing(MultiblockControllerMachine m, boolean planFlip) {
        if (!Syphon1Site.isCurrent(m) || m.hasFrontFacing()) {
            return m.getFrontFacing();
        }
        if (m.isFormed()) {
            return Syphon1Site.matchedFacing(m);
        }
        if (!(m.getLevel() instanceof ServerLevel level)) {
            return m.getFrontFacing();
        }
        Block target = BuiltInRegistries.BLOCK.get(FOOTING);
        Block collar = BuiltInRegistries.BLOCK.get(new ResourceLocation("gtceu", "inert_machine_casing"));
        Block approach = BuiltInRegistries.BLOCK.get(new ResourceLocation("gtceu", "high_power_casing"));
        Direction chosen = null;
        boolean complete = true;
        boolean ambiguous = false;
        for (Direction facing : NATIVE_ORDER) {
            DraconicModel.Placement pose = Syphon1Site.placement(m, facing, m.getUpwardsFacing(), planFlip);
            int rear = 0;
            int nearCollar = 0;
            int nearPower = 0;
            for (int z = ANCHOR_Z; z <= -19; z += 4) {
                for (int x : ANCHOR_X) {
                    int hit = Syphon1Site.witness(level, pose, x, 0, z, target);
                    complete &= hit >= 0;
                    if (hit > 0) ++rear;
                }
            }
            for (int x : new int[]{-8, 8}) {
                int a = Syphon1Site.witness(level, pose, x, 4, 44, collar);
                int b = Syphon1Site.witness(level, pose, x, 4, 47, approach);
                complete &= a >= 0 && b >= 0;
                if (a > 0) {
                    ++nearCollar;
                }
                if (b > 0) ++nearPower;
            }
            if (rear == 0 && nearCollar == 0 && nearPower == 0) continue;
            if (chosen != null) {
                return null;
            }
            chosen = facing;
            ambiguous = rear < 2 && (nearCollar == 0 || nearPower == 0);
        }
        if (!complete || ambiguous) {
            return null;
        }
        // No footing yet. Use the same initial orientation as GT's preview and native terminals.
        return chosen == null ? m.getFrontFacing() : chosen;
    }

    private static int witness(ServerLevel level, DraconicModel.Placement pose, int x, int y, int z, Block expected) {
        BlockPos pos = BlockPos.of(pose.pos(x, y, z));
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? -1 : (chunk.getBlockState(pos).is(expected) ? 1 : 0);
    }

    public static DraconicModel.Placement placement(MultiblockControllerMachine m, Direction front, Direction up, boolean flipped) {
        DraconicModel.Placement p = DraconicModel.Placement.at(m, front, up, flipped, -2, -48);
        return new DraconicModel.Placement(p.origin(), p.x().multiply(-1), p.y(), p.z().multiply(-1));
    }

    private void layout() {
        this.site = Syphon1Site.placement(this.machine, this.front, this.up, this.flipped);
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        this.site.basis().transformAab(new Vector3f(-60.5f, -0.5f, -59.5f), new Vector3f(60.5f, 106.5f, 49.5f), lo, hi);
        this.bounds = new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(this.site.center());
    }

    public static Syphon1Site preview(WorkableMultiblockMachine m) {
        if (!(Syphon1Site.matches(m) && m.isFormed() && m.getLevel() instanceof TrackedDummyWorld)) {
            return null;
        }
        Lock lock = m.getPatternLock();
        if (!lock.tryLock()) {
            return null;
        }
        try {
            MultiblockState state = m.getMultiblockState();
            LongOpenHashSet cache = state.cache;
            if (cache == null || state.hasError()) {
                return null;
            }
            Syphon1Site s = new Syphon1Site(m);
            s.up = m.getUpwardsFacing();
            s.flipped = state.isNeededFlip();
            if (m.hasFrontFacing()) {
                s.front = m.getFrontFacing();
            } else {
                for (Direction facing : NATIVE_ORDER) {
                    DraconicModel.Placement pose = Syphon1Site.placement(m, facing, s.up, s.flipped);
                    if (!cache.contains(pose.pos(ANCHOR_X[0], 0, ANCHOR_Z)) || !cache.contains(pose.pos(ANCHOR_X[1], 0, ANCHOR_Z))) continue;
                    if (s.front != null) {
                        return null;
                    }
                    s.front = facing;
                }
            }
            if (s.front == null) {
                return null;
            }
            s.layout();
            return s;
        }
        finally {
            lock.unlock();
        }
    }

    void accept(Syphon1Snapshots.Image d) {
        if (d.tick() < this.received || !Syphon1Site.matches(this.machine)) {
            return;
        }
        this.received = d.tick();
        this.formed = d.formed();
        this.info = d.motion();
        if (!this.formed) {
            this.site = null;
            this.bounds = null;
            return;
        }
        if (this.site == null || this.front != d.front() || this.up != d.up() || this.flipped != d.flipped()) {
            this.front = d.front();
            this.up = d.up();
            this.flipped = d.flipped();
            this.layout();
        }
    }

    public boolean formed() {
        if (!this.machine.getLevel().isClientSide) {
            return this.machine.isFormed() && this.site != null;
        }
        return this.formed && this.site != null && this.machine.getLevel().getGameTime() - this.received <= 60L;
    }

    public ShellImage.Motion motion() {
        return this.info;
    }

    public Syphon1Clock.Frame frame(long now, float part) {
        return Syphon1Clock.at(this.info, now, part);
    }

    public static int fluid(GTRecipe r) {
        if (r == null) {
            return 0;
        }
        FluidRecipeCapability cap = FluidRecipeCapability.CAP;
        int recognized = 0;
        for (Content output : r.getOutputContents(cap)) {
            for (FluidStack fs : cap.of(output.getContent()).getStacks()) {
                Fluid actual = fs.getFluid();
                int kind = actual == GTMaterials.Air.getFluid() || actual == GTMaterials.LiquidAir.getFluid() ? 1
                        : actual == GTMaterials.NetherAir.getFluid() || actual == GTMaterials.LiquidNetherAir.getFluid() ? 2
                        : actual == GTMaterials.EnderAir.getFluid() || actual == GTMaterials.LiquidEnderAir.getFluid() ? 3
                        : actual == GTLMaterials.BarnardaAir.getFluid() ? 4 : 0;
                if (kind == 0) continue;
                if (recognized != 0 && recognized != kind) {
                    return 0;
                }
                recognized = kind;
            }
        }
        return recognized;
    }

    private int classify(GTRecipe current) {
        if (current != this.classified) {
            this.classified = current;
            this.recipeFluid = Syphon1Site.fluid(current);
        }
        return this.recipeFluid;
    }

    public int visualFluid() {
        return Syphon1Site.palette(this.info);
    }

    public static int palette(ShellImage.Motion m) {
        return m.flags() >>> 3 & 7;
    }

    void tick(long now) {
        if (this.machine.getLevel().isClientSide || this.last == now) {
            return;
        }
        this.last = now;
        if (!this.machine.isFormed() || this.machine.getHolder().self().isRemoved()) {
            if (this.sent) {
                Syphon1Snapshots.send(this, false, now);
            }
            this.sent = false;
            this.site = null;
            this.bounds = null;
            this.classified = null;
            this.recipeFluid = this.shownFluid = 0;
            this.clock.reset(now);
            return;
        }
        if (this.site == null || this.machine.hasFrontFacing() && this.front != this.machine.getFrontFacing() || this.up != this.machine.getUpwardsFacing() || this.flipped != this.machine.isFlipped()) {
            if (!Syphon1Site.matches(this.machine)) {
                return;
            }
            Direction actual = Syphon1Site.matchedFacing(this.machine);
            if (actual == null) {
                return;
            }
            this.front = actual;
            this.up = this.machine.getUpwardsFacing();
            this.flipped = this.machine.isFlipped();
            this.layout();
        }
        RecipeLogic r = this.machine.getRecipeLogic();
        boolean running = false;
        if (r.isWorkingEnabled()) {
            if (r instanceof IConcurrentRecipeLogic concurrent && concurrent.isConcurrentEnabled()) {
                ConcurrentRecipeEngine engine = concurrent.getConcurrentEngine();
                int selected = 0;
                for (int i = 0, n = engine.getActiveCount(); i < n; ++i) {
                    ConcurrentProcess process = engine.getProcess(i);
                    if (process == null || process.getState() != ConcurrentProcess.State.WORKING) continue;
                    running = true;
                    int candidate = this.classify(process.getRecipe());
                    if (candidate == 0) continue;
                    if (selected == 0) {
                        selected = candidate;
                    }
                    if (candidate == this.shownFluid || this.shownFluid == 0) {
                        selected = candidate;
                        break;
                    }
                }
                if (running) {
                    this.shownFluid = selected;
                }
            } else if (r.isWorking()) {
                running = true;
                this.shownFluid = this.classify(r.getLastRecipe());
            }
        }
        this.clock.tick(running, r.isWorkingEnabled(), now);
        ShellImage.Motion next = this.clock.motion(IGTLRenderDisabled.isRenderDisabled(this.machine), this.shownFluid);
        boolean sync = !this.sent || !next.equals(this.info) || Math.floorMod(now + this.machine.getPos().asLong(), 20) == 0;
        this.info = next;
        if (sync) {
            Syphon1Snapshots.send(this, true, now);
        }
        this.sent = true;
    }

    public VoxelShape collision(BlockPos pos) {
        if (this.bounds == null || !this.bounds.intersects(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1) || !this.formed()) {
            return null;
        }
        long local = this.site.localCell(pos);
        return Syphon1Collider.shape(this.site, BlockPos.getX(local), BlockPos.getY(local), BlockPos.getZ(local), this.frame(this.machine.getLevel().getGameTime(), 0.0f));
    }
}

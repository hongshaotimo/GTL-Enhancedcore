// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;

public final class Te1Site {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "titan_crip_earthbore");
    public final WorkableMultiblockMachine machine;
    private Te1Frame last;
    private Direction front;
    private Direction up;
    private boolean flipped;
    private long lastWork = -4611686018427387904L;
    private long sampled = Long.MIN_VALUE;
    private Te1Frame sampledFrame;
    private Te1Collider.Pose collisionPose;
    private final Long2ObjectOpenHashMap<VoxelShape> cache = new Long2ObjectOpenHashMap<>();

    public Te1Site(WorkableMultiblockMachine m) {
        this.machine = m;
        Te1Collider.warm();
    }

    public static boolean matches(WorkableMultiblockMachine m) {
        if (ID.equals(m.getDefinition().getId()) && MachineOverrideConfig.current().replaceOriginalStructures()) {
            BlockPattern p = m.getPattern();
            if (p != null && p.aisleRepetitions.length == 100) {
                BlockPatternAccessor ap = (BlockPatternAccessor)p;
                int[] c = ap.enhanced$getCenterOffset();
                TraceabilityPredicate[][][] g = ap.gtlEnhancedcore$getBlockMatches();
                return c[0] == 102 && c[1] == 2 && c[2] == 98 && g.length == 100 && g[0].length == 131 && g[0][0].length == 125;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public static Te1Frame preview(WorkableMultiblockMachine m) {
        return matches(m) ? Te1Frame.idle(Te1Placement.at(m, m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped())) : null;
    }

    void tick(long now) {
        WorkableMultiblockMachine m = this.machine;
        if (m.getLevel() != null && !m.getLevel().isClientSide) {
            if (m.isFormed() && !m.getHolder().self().isRemoved()) {
                boolean layout = this.last == null || this.front != m.getFrontFacing() || this.up != m.getUpwardsFacing() || this.flipped != m.isFlipped();
                if (layout && !matches(m)) {
                    this.detach();
                } else {
                    RecipeLogic logic = m.getRecipeLogic();
                    boolean powered = logic != null && logic.isWorkingEnabled();
                    if (powered && logic.isWorking()) {
                        this.lastWork = now;
                    }

                    boolean run = powered && now - this.lastWork < 2L;
                    boolean fx = !IGTLRenderDisabled.isRenderDisabled(m);
                    if (layout || this.last.rolling != run || this.last.effects != fx || Math.floorMod(now + m.getPos().asLong(), 20) == 0) {
                        this.front = m.getFrontFacing();
                        this.up = m.getUpwardsFacing();
                        this.flipped = m.isFlipped();
                        Placement p = layout ? Te1Placement.at(m, this.front, this.up, this.flipped) : this.last.placement;
                        Te1Clock.State clock = this.last == null ? Te1Clock.State.IDLE : this.last.pose(now, 0.0F);
                        this.last = new Te1Frame(p, now, run, fx, clock);
                        Te1Snapshots.send(m, this.last);
                    }
                }
            } else {
                this.detach();
            }
        }
    }

    public void detach() {
        if (this.machine.getLevel() != null) {
            if (this.machine.getLevel().isClientSide) {
                DraconicVolumes.of(this.machine.getLevel()).te1Views.forget(this.machine.getPos());
            } else if (this.last != null) {
                Te1Snapshots.send(this.machine, null);
            }

            this.last = null;
            this.lastWork = -4611686018427387904L;
            this.sampledFrame = null;
            this.cache.clear();
        }
    }

    public Te1Frame latest() {
        if (this.machine.getHolder().self().isRemoved()) {
            return null;
        } else if (this.machine.getLevel().isClientSide) {
            return DraconicVolumes.of(this.machine.getLevel()).te1Views.get(this.machine.getPos());
        } else {
            return this.machine.isFormed() ? this.last : null;
        }
    }

    public boolean intersects(AABB b) {
        Te1Frame f = this.latest();
        return f != null && f.bounds.intersects(b);
    }

    public VoxelShape collision(BlockPos pos) {
        Te1Frame f = this.latest();
        if (f != null && Te1Collider.ready() && f.bounds.intersects(new AABB(pos))) {
            long loc = f.placement.localCell(pos);
            int x = BlockPos.getX(loc);
            int y = BlockPos.getY(loc);
            int z = BlockPos.getZ(loc);
            if (Math.abs(x) <= 52 && y >= 0 && y <= 67 && Math.abs(z) <= 44) {
                long now = this.machine.getLevel().getGameTime();
                if (this.sampledFrame != f || this.sampled != now) {
                    this.collisionPose = new Te1Collider.Pose(f.pose(now, 0.0F));
                    this.sampled = now;
                    this.sampledFrame = f;
                    this.cache.clear();
                }

                VoxelShape prior = this.cache.get(loc);
                if (prior != null) {
                    return prior.isEmpty() ? null : prior;
                } else {
                    VoxelShape shape = Te1Collider.shape(f.placement, x, y, z, this.collisionPose);
                    if (this.cache.size() < 4096) {
                        this.cache.put(loc, shape == null ? Shapes.empty() : shape);
                    }

                    return shape;
                }
            } else {
                return null;
            }
        } else {
            return null;
        }
    }
}

// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.machine.dt3.Dt3VisualState;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;

public final class Dt3Site {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "dimensionally_transcendent_plasma_forge");
    public final WorkableMultiblockMachine machine;
    private Dt3Frame last;
    private Direction front;
    private Direction up;
    private boolean flipped;
    private final float[] offsets = new float[12];
    private long sampled = Long.MIN_VALUE;
    private Dt3Frame sampledFrame;

    public Dt3Site(WorkableMultiblockMachine m) {
        this.machine = m;
        Dt3Collider.warm();
    }

    public static boolean matches(WorkableMultiblockMachine m) {
        if (ID.equals(m.getDefinition().getId()) && MachineOverrideConfig.current().replaceOriginalStructures()) {
            BlockPattern p = m.getPattern();
            if (p != null && p.aisleRepetitions.length == 100) {
                BlockPatternAccessor ap = (BlockPatternAccessor)p;
                int[] c = ap.enhanced$getCenterOffset();
                TraceabilityPredicate[][][] g = ap.gtlEnhancedcore$getBlockMatches();
                return c[0] == 86 && c[1] == 3 && c[2] == 99 && g.length == 100 && g[0].length == 126 && g[0][0].length == 173;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public static Dt3Frame preview(WorkableMultiblockMachine m) {
        return matches(m) ? Dt3Frame.idle(Placement.at(m, m.getFrontFacing(), m.getUpwardsFacing(), m.isFlipped(), -3, -52)) : null;
    }

    void tick(long t) {
        WorkableMultiblockMachine m = this.machine;
        if (m.getLevel() != null && !m.getLevel().isClientSide) {
            if (m.isFormed() && !m.getHolder().self().isRemoved() && m instanceof Dt3VisualState v) {
                boolean layout = this.last == null || this.front != m.getFrontFacing() || this.up != m.getUpwardsFacing() || this.flipped != m.isFlipped();
                if (layout && !matches(m)) {
                    this.detach();
                } else {
                    int heat = v.centralHeat();
                    int mask = v.runningMask() & (heat > 0 ? 7 : 3);
                    boolean fx = !IGTLRenderDisabled.isRenderDisabled(m);
                    if (layout
                        || this.last.mask != mask
                        || this.last.heat != heat
                        || this.last.effects != fx
                        || Math.floorMod(t + m.getPos().asLong(), 20) == 0) {
                        this.front = m.getFrontFacing();
                        this.up = m.getUpwardsFacing();
                        this.flipped = m.isFlipped();
                        Placement p = layout ? Placement.at(m, this.front, this.up, this.flipped, -3, -52) : this.last.placement;
                        int cl = 0;
                        int ra = 0;
                        if (this.last != null) {
                            for (int i = 0; i < 3; i++) {
                                if (i != 2 || heat != 0) {
                                    cl |= this.last.nextClock(i, t) << 8 * i;
                                    ra |= this.last.nextRamp(i, t) << 8 * i;
                                }
                            }
                        }

                        this.last = new Dt3Frame(p, t, mask, heat, cl, ra, fx);
                        Dt3Snapshots.send(m, this.last);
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
                DraconicVolumes.of(this.machine.getLevel()).dt3Views.forget(this.machine.getPos());
            } else if (this.last != null) {
                Dt3Snapshots.send(this.machine, null);
            }

            this.last = null;
            this.sampledFrame = null;
        }
    }

    public Dt3Frame latest() {
        if (this.machine.getHolder().self().isRemoved()) {
            return null;
        } else if (this.machine.getLevel().isClientSide) {
            return DraconicVolumes.of(this.machine.getLevel()).dt3Views.get(this.machine.getPos());
        } else {
            return this.machine.isFormed() ? this.last : null;
        }
    }

    public boolean intersects(AABB box) {
        Dt3Frame f = this.latest();
        return f != null && f.bounds.intersects(box);
    }

    public VoxelShape collision(BlockPos pos) {
        Dt3Frame f = this.latest();
        if (f != null && f.bounds.intersects(new AABB(pos))) {
            Placement p = f.placement;
            long l = p.localCell(pos);
            int x = BlockPos.getX(l);
            int y = BlockPos.getY(l);
            int z = BlockPos.getZ(l);
            if (Math.abs(x) <= 93 && y >= 0 && y <= 130 && z >= -47 && z <= 49) {
                long now = this.machine.getLevel().getGameTime();
                if (this.sampledFrame != f || this.sampled != now) {
                    f.travelAt(now, 0.0F, this.offsets);
                    this.sampled = now;
                    this.sampledFrame = f;
                }

                return Dt3Collider.shape(p, pos, x, y, z, this.offsets);
            } else {
                return null;
            }
        } else {
            return null;
        }
    }
}

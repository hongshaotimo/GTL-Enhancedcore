// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

public final class Quantum2Site {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "qft");
    public final WorkableMultiblockMachine machine;
    public Placement site;
    private Direction front;
    private Direction up;
    private boolean flipped;
    public AABB bounds;
    private long last = Long.MIN_VALUE;
    private long rx = Long.MIN_VALUE;
    private boolean sentFormed;
    private boolean sentWorking;
    private boolean rxWorking;
    private boolean rxFormed;
    private long started;
    private long stopped;
    private boolean everWorking;
    private boolean grace;
    private long graceSince;

    public boolean formed() {
        return this.machine.getLevel().isClientSide ? this.rxFormed && this.machine.getLevel().getGameTime() - this.rx <= 60L : this.machine.isFormed();
    }

    void accept(Quantum2Snapshots.Image d) {
        if (d.tick() >= this.rx && matches(this.machine)) {
            this.rx = d.tick();
            this.started = d.started();
            this.stopped = d.stopped();
            this.everWorking = d.played();
            this.rxWorking = d.work();
            this.rxFormed = d.formed();
            if (!this.rxFormed) {
                this.site = null;
                this.bounds = null;
                this.everWorking = false;
                this.last = Long.MIN_VALUE;
            } else {
                if (this.site == null || this.front != d.front() || this.up != d.up() || this.flipped != d.flipped()) {
                    this.front = d.front();
                    this.up = d.up();
                    this.flipped = d.flipped();
                    this.layout();
                }

                this.last = Long.MIN_VALUE;
                this.tick(this.machine.getLevel().getGameTime());
            }
        }
    }

    public static boolean matches(WorkableMultiblockMachine m) {
        if (ID.equals(m.getDefinition().getId()) && MachineOverrideConfig.current().replaceOriginalStructures()) {
            BlockPattern p = m.getPattern();
            if (p != null && p.aisleRepetitions.length == 161) {
                int[] c = ((BlockPatternAccessor)p).enhanced$getCenterOffset();
                TraceabilityPredicate[][][] grid = ((BlockPatternAccessor)p).gtlEnhancedcore$getBlockMatches();
                return c[0] == 80 && c[1] == 13 && c[2] == 157 && grid.length == 161 && grid[0].length == 161 && grid[0][0].length == 161;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public Quantum2Site(WorkableMultiblockMachine m) {
        this.machine = m;
        if (m.getLevel() != null && !m.getLevel().isClientSide) {
            Quantum2Collider.warm();
        }
    }

    private void layout() {
        WorkableMultiblockMachine m = this.machine;
        this.site = Placement.at(m, this.front, this.up, this.flipped, 67, -77);
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        this.site.basis().transformAab(new Vector3f(-86.0F, -86.0F, -86.0F), new Vector3f(86.0F, 86.0F, 86.0F), lo, hi);
        this.bounds = new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(this.site.center());
    }

    public static Quantum2Site preview(WorkableMultiblockMachine m) {
        if (!matches(m)) {
            return null;
        } else {
            Quantum2Site s = new Quantum2Site(m);
            s.front = m.getFrontFacing();
            s.up = m.getUpwardsFacing();
            s.flipped = m.isFlipped();
            s.layout();
            return s;
        }
    }

    public void tick(long now) {
        if (this.machine.getLevel().isClientSide) {
            if (!this.formed()) {
                this.site = null;
                this.bounds = null;
            } else {
                this.last = now;
            }
        } else if (!this.machine.isFormed()) {
            if (this.sentFormed) {
                Quantum2Snapshots.send(this, false, false, now, this.started, this.stopped, false);
                this.sentFormed = false;
                this.sentWorking = false;
                this.grace = false;
            }

            this.site = null;
            this.bounds = null;
            this.everWorking = false;
            this.last = Long.MIN_VALUE;
        } else {
            if (this.site == null
                || this.front != this.machine.getFrontFacing()
                || this.up != this.machine.getUpwardsFacing()
                || this.flipped != this.machine.isFlipped()) {
                if (!matches(this.machine)) {
                    this.site = null;
                    this.bounds = null;
                    return;
                }

                this.front = this.machine.getFrontFacing();
                this.up = this.machine.getUpwardsFacing();
                this.flipped = this.machine.isFlipped();
                this.layout();
            }

            if (this.last != now) {
                boolean work = this.machine.getRecipeLogic() != null && this.machine.getRecipeLogic().isWorking();
                if (!work && this.sentWorking && this.machine.getRecipeLogic().isWorkingEnabled()) {
                    if (!this.grace) {
                        this.grace = true;
                        this.graceSince = now;
                    }

                    work = now - this.graceSince < 2L;
                } else if (work) {
                    this.grace = false;
                }

                if (work && !this.sentWorking) {
                    this.started = now;
                    this.everWorking = true;
                }

                if (!work && this.sentWorking) {
                    this.stopped = now;
                    this.grace = false;
                }

                if (!this.sentFormed || this.sentWorking != work || Math.floorMod(now + this.machine.getPos().asLong(), 20) == 0) {
                    Quantum2Snapshots.send(this, true, work, now, this.started, this.stopped, this.everWorking);
                }

                this.sentFormed = true;
                this.sentWorking = work;
                this.last = now;
            }
        }
    }

    private static float live(double age) {
        return age < 20.0 ? (float)(48.0 + 1.2 * Math.max(0.0, age)) : (float)(72.0 + 1.2 * ((age - 20.0) % 160.0));
    }

    public float[] weights(long tick, float partial) {
        boolean work = this.machine.getLevel().isClientSide ? this.rxWorking : this.sentWorking;
        double now = (double)tick + partial;
        if (work) {
            return new float[]{1.0F, live(now - this.started), 16.0F};
        } else if (!this.everWorking) {
            return new float[]{0.0F, 72.0F, 16.0F};
        } else {
            double age = Math.max(0.0, now - this.stopped);
            float f = (float)Math.clamp(age / 20.0, 0.0, 1.0);
            f = f * f * (3.0F - 2.0F * f);
            return new float[]{1.0F - f, live(this.stopped - this.started), (float)Math.min(335.999, 264.0 + age * 1.2)};
        }
    }

    public static float offset(int group, int axis, float[] weights) {
        float b = Quantum2Pose.get(group, axis, weights[2]);
        return b + weights[0] * (Quantum2Pose.get(group, axis, weights[1]) - b);
    }

    public VoxelShape collision(BlockPos pos) {
        if (this.bounds != null && this.bounds.intersects(new AABB(pos)) && this.formed()) {
            long local = this.site.localCell(pos);
            int x = BlockPos.getX(local);
            int y = BlockPos.getY(local);
            int z = BlockPos.getZ(local);
            return Math.abs(x) <= 86 && Math.abs(y) <= 86 && Math.abs(z) <= 86
                ? Quantum2Collider.shape(this.site, pos, x, y, z, this.weights(this.machine.getLevel().getGameTime(), 1.0F))
                : null;
        } else {
            return null;
        }
    }
}

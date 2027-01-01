// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtladd.gtladditions.common.recipe.GTLAddRecipesTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

public final class Macro3Site {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "macro_atomic_resonant_fragment_stripper");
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
    private boolean fragment;
    private boolean sentFragment;
    private float rxOpen;
    private float prev;
    private float opening;

    public boolean stripping() {
        return this.fragment;
    }

    public boolean formed() {
        return this.machine.getLevel().isClientSide ? this.rxFormed && this.machine.getLevel().getGameTime() - this.rx <= 60L : this.machine.isFormed();
    }

    void accept(Macro3Snapshots.Image d) {
        if (d.tick() >= this.rx && matches(this.machine)) {
            this.rx = d.tick();
            this.rxOpen = d.open();
            this.rxWorking = d.work();
            this.rxFormed = d.formed();
            this.fragment = d.fragment();
            if (!this.rxFormed) {
                this.site = null;
                this.bounds = null;
                this.opening = this.prev = 0.0F;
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
            if (p != null && p.aisleRepetitions.length == 88) {
                int[] c = ((BlockPatternAccessor)p).enhanced$getCenterOffset();
                TraceabilityPredicate[][][] grid = ((BlockPatternAccessor)p).gtlEnhancedcore$getBlockMatches();
                return c[0] == 94 && c[1] == 27 && c[2] == 87 && grid.length == 88 && grid[0].length == 207 && grid[0][0].length == 189;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public Macro3Site(WorkableMultiblockMachine m) {
        this.machine = m;
        if (m.getLevel() != null && !m.getLevel().isClientSide) {
            Macro3Collider.warm();
        }
    }

    private void layout() {
        WorkableMultiblockMachine m = this.machine;
        this.site = Placement.at(m, this.front, this.up, this.flipped, 76, -45);
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        this.site.basis().transformAab(new Vector3f(-96.0F, -105.0F, -66.0F), new Vector3f(96.0F, 105.0F, 66.0F), lo, hi);
        this.bounds = new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(this.site.center());
    }

    public static Macro3Site preview(WorkableMultiblockMachine m) {
        if (!matches(m)) {
            return null;
        } else {
            Macro3Site s = new Macro3Site(m);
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
            } else if (now != this.last) {
                float delta = (float)Math.clamp(now - this.rx, -1L, 60L);
                float direction = this.rxWorking ? 0.05F : -0.05F;
                this.opening = Math.clamp(this.rxOpen + delta * direction, 0.0F, 1.0F);
                this.prev = Math.clamp(this.rxOpen + (delta - 1.0F) * direction, 0.0F, 1.0F);
                this.last = now;
            }
        } else if (!this.machine.isFormed()) {
            if (this.sentFormed) {
                Macro3Snapshots.send(this, false, false, false, now, 0.0F);
                this.sentFormed = false;
            }

            this.site = null;
            this.bounds = null;
            this.prev = this.opening = 0.0F;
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
                this.prev = this.opening;
                if (this.last != Long.MIN_VALUE && now - this.last <= 2L && this.machine.isFormed()) {
                    RecipeLogic logic = this.machine.getRecipeLogic();
                    boolean work = logic != null && logic.isWorking();
                    this.opening = Math.clamp(this.opening + (work ? 0.05F : -0.05F), 0.0F, 1.0F);
                } else {
                    this.opening = this.prev = 0.0F;
                }

                RecipeLogic logic = this.machine.getRecipeLogic();
                boolean work = logic != null && logic.isWorking();
                if (work) {
                    this.fragment = this.machine.getRecipeType() == GTLAddRecipesTypes.INSTANCE.getSTAR_CORE_STRIPPER();
                }

                if (!this.sentFormed
                    || this.sentWorking != work
                    || this.sentFragment != this.fragment
                    || Math.floorMod(now + this.machine.getPos().asLong(), 20) == 0) {
                    Macro3Snapshots.send(this, true, work, this.fragment, now, this.opening);
                }

                this.sentFormed = true;
                this.sentWorking = work;
                this.sentFragment = this.fragment;
                this.last = now;
            }
        }
    }

    public float[] weights(long tick, float partial) {
        float raw = this.prev + (this.opening - this.prev) * partial;
        return new float[]{raw * raw * (3.0F - 2.0F * raw), 72.0F + (Math.floorMod(tick, 160) + partial) % 160.0F * 1.2F};
    }

    public static float offset(int group, int axis, float[] weights) {
        return Macro3Pose.get(group, axis, weights[1]) * weights[0];
    }

    public VoxelShape collision(BlockPos pos) {
        if (this.bounds != null && this.bounds.intersects(new AABB(pos)) && this.formed()) {
            long local = this.site.localCell(pos);
            int x = BlockPos.getX(local);
            int y = BlockPos.getY(local);
            int z = BlockPos.getZ(local);
            return Math.abs(x) <= 88 && Math.abs(y) <= 94 && Math.abs(z) <= 65
                ? Macro3Collider.shape(this.site, pos, x, y, z, this.weights(this.machine.getLevel().getGameTime(), 1.0F))
                : null;
        } else {
            return null;
        }
    }
}

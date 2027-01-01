// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Vector3f;

public final class Stellar2Site {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "star_ultimate_material_forge_factory");
    public final WorkableMultiblockMachine machine;
    public Placement site;
    public AABB bounds;
    private Direction front;
    private Direction up;
    private boolean flipped;
    private boolean sent;
    private boolean formed;
    private long last = Long.MIN_VALUE;
    private long received = Long.MIN_VALUE;
    private Motion info = Motion.STILL;
    private final Stellar2Clock clock = new Stellar2Clock();

    Stellar2Site(WorkableMultiblockMachine m) {
        this.machine = m;
        if (!m.getLevel().isClientSide) {
            Stellar2Collider.warm();
        }
    }

    public static boolean matches(WorkableMultiblockMachine m) {
        if (ID.equals(m.getDefinition().getId()) && MachineOverrideConfig.current().replaceOriginalStructures()) {
            BlockPattern p = m.getPattern();
            if (p != null && p.aisleRepetitions.length == 131) {
                BlockPatternAccessor accessor = (BlockPatternAccessor)p;
                int[] c = accessor.enhanced$getCenterOffset();
                TraceabilityPredicate[][][] a = accessor.gtlEnhancedcore$getBlockMatches();
                return c[0] == 65 && c[1] == 61 && c[2] == 130 && a.length == 131 && a[0].length == 200 && a[0][0].length == 317;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public static Placement placement(WorkableMultiblockMachine m, Direction front, Direction up, boolean flipped) {
        Placement base = Placement.at(m, front, up, flipped, 19, -68);
        BlockPos n = BlockPos.of(base.pos(-85, 0, 0));
        return new Placement(n, base.x(), base.y(), base.z());
    }

    private void layout() {
        this.site = placement(this.machine, this.front, this.up, this.flipped);
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        this.site.basis().transformAab(new Vector3f(-166.5F, -87.25F, -68.75F), new Vector3f(150.5F, 119.5F, 62.5F), lo, hi);
        this.bounds = new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(this.site.center());
    }

    public static Stellar2Site preview(WorkableMultiblockMachine m) {
        if (!matches(m)) {
            return null;
        } else {
            Stellar2Site s = new Stellar2Site(m);
            s.front = m.getFrontFacing();
            s.up = m.getUpwardsFacing();
            s.flipped = m.isFlipped();
            s.layout();
            return s;
        }
    }

    void accept(Stellar2Snapshots.Image d) {
        if (d.tick() >= this.received && matches(this.machine)) {
            this.received = d.tick();
            this.formed = d.formed();
            this.info = d.motion();
            if (!this.formed) {
                this.site = null;
                this.bounds = null;
            } else {
                if (this.site == null || this.front != d.front() || this.up != d.up() || this.flipped != d.flipped()) {
                    this.front = d.front();
                    this.up = d.up();
                    this.flipped = d.flipped();
                    this.layout();
                }
            }
        }
    }

    public boolean formed() {
        return !this.machine.getLevel().isClientSide
            ? this.machine.isFormed() && this.site != null
            : this.formed && this.site != null && this.machine.getLevel().getGameTime() - this.received <= 60L;
    }

    public Motion motion() {
        return this.info;
    }

    public Stellar2Clock.Frame frame(long now, float part) {
        return Stellar2Clock.frame(this.info.has(1), this.info.event(), this.info.count(), now, part);
    }

    void tick(long now) {
        if (!this.machine.getLevel().isClientSide && this.last != now) {
            this.last = now;
            if (this.machine.isFormed() && !this.machine.getHolder().self().isRemoved()) {
                if (this.site == null
                    || this.front != this.machine.getFrontFacing()
                    || this.up != this.machine.getUpwardsFacing()
                    || this.flipped != this.machine.isFlipped()) {
                    if (!matches(this.machine)) {
                        return;
                    }

                    this.front = this.machine.getFrontFacing();
                    this.up = this.machine.getUpwardsFacing();
                    this.flipped = this.machine.isFlipped();
                    this.layout();
                }

                RecipeLogic r = this.machine.getRecipeLogic();
                this.clock.tick(r.isWorking(), r.isWorkingEnabled(), now);
                Motion next = this.clock.motion(IGTLRenderDisabled.isRenderDisabled(this.machine));
                boolean sync = !this.sent || !next.equals(this.info) || Math.floorMod(now + this.machine.getPos().asLong(), 20) == 0;
                this.info = next;
                if (sync) {
                    Stellar2Snapshots.send(this, true, now);
                }

                this.sent = true;
            } else {
                if (this.sent) {
                    Stellar2Snapshots.send(this, false, now);
                }

                this.sent = false;
                this.site = null;
                this.bounds = null;
                this.clock.reset(now);
            }
        }
    }

    public VoxelShape collision(BlockPos pos) {
        if (this.bounds != null
            && this.bounds.intersects(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)
            && this.formed()) {
            long local = this.site.localCell(pos);
            return Stellar2Collider.shape(
                this.site,
                BlockPos.getX(local),
                BlockPos.getY(local),
                BlockPos.getZ(local),
                this.frame(this.machine.getLevel().getGameTime(), 1.0F)
            );
        } else {
            return null;
        }
    }
}

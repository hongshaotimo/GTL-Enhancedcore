// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Vector3f;

public final class Mass1Site {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "a_mass_fabricator");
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
    private final Mass1Clock clock = new Mass1Clock();
    private GTRecipe classified;
    private int recipeFluid;
    private int shownFluid;
    private static final ResourceLocation UU = new ResourceLocation("gtceu", "uu_matter");
    private static final ResourceLocation PLASMA = new ResourceLocation("gtceu", "quasifissioning_plasma");

    Mass1Site(WorkableMultiblockMachine m) {
        this.machine = m;
        if (!m.getLevel().isClientSide) {
            Mass1Collider.warm();
        }
    }

    public static boolean matches(WorkableMultiblockMachine m) {
        if (ID.equals(m.getDefinition().getId()) && MachineOverrideConfig.current().replaceOriginalStructures()) {
            BlockPattern p = m.getPattern();
            if (p != null && p.aisleRepetitions.length == 147) {
                BlockPatternAccessor accessor = (BlockPatternAccessor)p;
                int[] c = accessor.enhanced$getCenterOffset();
                TraceabilityPredicate[][][] a = accessor.gtlEnhancedcore$getBlockMatches();
                return c[0] == 157 && c[1] == 193 && c[2] == 146 && a.length == 147 && a[0].length == 275 && a[0][0].length == 315;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public static Placement placement(WorkableMultiblockMachine m, Direction front, Direction up, boolean flipped) {
        return Placement.at(m, front, up, flipped, -58, -83);
    }

    private void layout() {
        this.site = placement(this.machine, this.front, this.up, this.flipped);
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        this.site.basis().transformAab(new Vector3f(-157.5F, -135.5F, -93.56F), new Vector3f(157.5F, 139.5F, 63.5F), lo, hi);
        this.bounds = new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(this.site.center());
    }

    public static Mass1Site preview(WorkableMultiblockMachine m) {
        if (!matches(m)) {
            return null;
        } else {
            Mass1Site s = new Mass1Site(m);
            s.front = m.getFrontFacing();
            s.up = m.getUpwardsFacing();
            s.flipped = m.isFlipped();
            s.layout();
            return s;
        }
    }

    void accept(Mass1Snapshots.Image d) {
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

    public Mass1Clock.Frame frame(long now, float part) {
        return Mass1Clock.frame(this.info.has(1), this.info.event(), this.info.count(), now, part);
    }

    public static int fluid(GTRecipe r) {
        if (r == null) {
            return 0;
        } else {
            FluidRecipeCapability cap = FluidRecipeCapability.CAP;
            int recognized = 0;

            for (Content output : r.getOutputContents(cap)) {
                for (FluidStack fs : cap.of(output.getContent()).getStacks()) {
                    ResourceLocation key = ForgeRegistries.FLUIDS.getKey(fs.getFluid());
                    int kind = UU.equals(key) ? 1 : (PLASMA.equals(key) ? 2 : 0);
                    if (kind != 0) {
                        if (recognized != 0 && recognized != kind) {
                            return 0;
                        }

                        recognized = kind;
                    }
                }
            }

            return recognized;
        }
    }

    public int visualFluid() {
        return this.info.has(16) ? 2 : 1;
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
                boolean running = r.isWorking() && r.isWorkingEnabled();
                if (running) {
                    GTRecipe current = r.getLastRecipe();
                    if (current != this.classified) {
                        this.classified = current;
                        this.recipeFluid = fluid(current);
                    }

                    if (this.recipeFluid != 0) {
                        this.shownFluid = this.recipeFluid;
                    }
                }

                this.clock.tick(running && this.recipeFluid != 0, r.isWorkingEnabled() && (!running || this.recipeFluid != 0), now);
                Motion next = this.clock.motion(IGTLRenderDisabled.isRenderDisabled(this.machine), this.shownFluid);
                boolean sync = !this.sent || !next.equals(this.info) || Math.floorMod(now + this.machine.getPos().asLong(), 20) == 0;
                this.info = next;
                if (sync) {
                    Mass1Snapshots.send(this, true, now);
                }

                this.sent = true;
            } else {
                if (this.sent) {
                    Mass1Snapshots.send(this, false, now);
                }

                this.sent = false;
                this.site = null;
                this.bounds = null;
                this.classified = null;
                this.recipeFluid = this.shownFluid = 0;
                this.clock.reset(now);
            }
        }
    }

    public VoxelShape collision(BlockPos pos) {
        if (this.bounds != null
            && this.bounds.intersects(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)
            && this.formed()) {
            long local = this.site.localCell(pos);
            return Mass1Collider.shape(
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

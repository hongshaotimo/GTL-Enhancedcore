package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.machine.AstrographClock;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class AstrographShell {
    public static final ResourceLocation ID = new ResourceLocation("gtladditions", "arcanic_astrograph");
    static final int HEIGHT = 90, DEPTH = -95;
    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures() && GtlMegastructurePatterns.targets(ID); }
    public record Layout(DraconicModel.Placement placement, Matrix4f basis, AABB bounds, int[] masks) {}
    public final WorkableMultiblockMachine machine;
    private volatile Layout layout;
    public final AstrographClock clock;
    public final Animation animation = new Animation();

    AstrographShell(WorkableMultiblockMachine machine) {
        this.machine = machine;
        this.clock = ((AstrographClock.Access) machine).enhanced$astrographClock();
    }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        return DraconicModel.Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(),
                machine.isFlipped(), HEIGHT, DEPTH);
    }

    /** Full animation, including optical sweeps. X and Z are symmetric under the model basis flip. */
    public static final AABB MODEL_BOUNDS = new AABB(-161, -101, -98, 161, 113, 98);

    public static AABB bounds(DraconicModel.Placement place) {
        var lo = new Vector3f();
        var hi = new Vector3f();
        var box = MODEL_BOUNDS;
        place.basis().transformAab((float) box.minX, (float) box.minY, (float) box.minZ,
                (float) box.maxX, (float) box.maxY, (float) box.maxZ, lo, hi);
        return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(place.center());
    }

    public Layout layout() { return layout; }

    void update() {
        if (!machine.isFormed() || machine.getHolder().self().isRemoved()) {
            layout = null;
            animation.reset();
            return;
        }
        var place = placement(machine);
        if (layout != null && layout.placement.equals(place)) return;
        var basis = place.basis();
        int[] masks = new int[256];
        var dir = new Vector3f();
        for (int i = 0; i < 8; i++) {
            basis.transformDirection((i&1)*2-1,(i&2)-1,(i>>2)*2-1,dir);
            masks[1<<i] = 1 << ((dir.x>0?1:0) | (dir.y>0?2:0) | (dir.z>0?4:0));
        }
        for (int i=3; i<256; i++) masks[i] = masks[i&(i-1)] | masks[Integer.lowestOneBit(i)];
        layout = new Layout(place, basis.scale(-1,1,-1), bounds(place), masks);
    }

    public float drive() { return animation.drive(); }
    public float compression() { return animation.compression(); }
    public float population() { return animation.population(); }

    public void clientTick(long time, boolean effects) {
        if (!effects || layout == null) { animation.reset(); return; }
        // Native status and the clock together cover sub-tick work.
        animation.tick(time, true, machine.getRecipeLogic().isWorking() || clock.driving(time),
                clock.compressing(time), clock.arrays());
    }

    public static final class Animation {
        private long lastTick = Long.MIN_VALUE;
        private float drive, compression, population;
        public float drive() { return drive; }
        public float compression() { return compression; }
        public float population() { return population; }
        public void copyFrom(Animation source) {
            lastTick = source.lastTick; drive = source.drive; compression = source.compression;
            population = source.population;
        }
        private void reset() {
            lastTick = Long.MIN_VALUE;
            drive = compression = population = 0;
        }
        public void tick(long time, boolean effects, boolean live, boolean compressing, long arrays) {
            if (!effects) { reset(); return; }
            if (lastTick == time) return;
            if (time < lastTick) reset();
            lastTick = time;
            drive = Math.clamp(drive + (live ? 1f/6 : -1f/24), 0f, 1f);
            compression = Math.clamp(compression + (compressing ? 1f/12 : -1f/36), 0f, 1f);
            float target = (float)Math.min(1, Math.log1p(arrays) / (24 * Math.log(2)));
            population += Math.clamp(target - population, -1f/48, 1f/48);
        }
    }

    boolean intersects(AABB box) {
        var l = layout;
        return l != null && machine.isFormed() && l.bounds.intersects(box);
    }

    int mask(BlockPos pos) {
        var l = layout;
        if (l == null || !l.bounds.contains(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5) || !machine.isFormed()
                || machine.getHolder().self().isRemoved() || AstrographCollision.INSTANCE == null) return 0;
        long cell = l.placement.localCell(pos);
        return l.masks[AstrographCollision.INSTANCE.mask(BlockPos.getX(cell), BlockPos.getY(cell), BlockPos.getZ(cell),
                machine.getLevel().getGameTime())];
    }
}

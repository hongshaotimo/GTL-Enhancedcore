package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class HarmonyShell {
    public static final ResourceLocation ID = new ResourceLocation("gtceu", "eye_of_harmony");
    static final int HEIGHT = 111, DEPTH = -112;
    private static final float HALF_SIZE = 112.5f;
    public static boolean enabled() { return MachineOverrideConfig.current().replaceOriginalStructures(); }
    public record Layout(DraconicModel.Placement placement, Matrix4f basis, AABB bounds, int[] masks) {}
    public final WorkableMultiblockMachine machine;
    private volatile Layout layout;
    public final Animation animation = new Animation();

    HarmonyShell(WorkableMultiblockMachine machine) { this.machine = machine; }

    public static DraconicModel.Placement placement(MultiblockControllerMachine machine) {
        return DraconicModel.Placement.at(machine, machine.getFrontFacing(), machine.getUpwardsFacing(),
                machine.isFlipped(), HEIGHT, DEPTH);
    }

    public static AABB bounds(DraconicModel.Placement place) {
        var lo = new Vector3f();
        var hi = new Vector3f();
        place.basis().transformAab(new Vector3f(-HALF_SIZE), new Vector3f(HALF_SIZE), lo, hi);
        return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(place.center());
    }

    public Layout layout() { return layout; }

    void update() {
        if (!machine.isFormed() || machine.getHolder().self().isRemoved()) {
            layout = null;
            animation.lastWorking = Long.MIN_VALUE;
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

    // The two paid threads share one synchronized RecipeLogic status.
    public float drive(long tick, float partial, boolean effects) {
        return animation.drive(tick, partial, effects && layout != null,
                effects && layout != null && machine.getRecipeLogic().isWorking());
    }

    public static final class Animation {
        private long lastWorking = Long.MIN_VALUE;
        public void copyFrom(Animation source) { lastWorking = source.lastWorking; }
        public float drive(long tick, float partial, boolean effects, boolean working) {
            if (!effects) lastWorking = Long.MIN_VALUE;
            else if (working) lastWorking = tick;
            if (lastWorking == Long.MIN_VALUE || tick < lastWorking) return 0;
            return Math.clamp((28 - (tick - lastWorking) - partial) / 18f, 0f, 1f);
        }
    }

    boolean intersects(AABB box) {
        var l = layout;
        return l != null && machine.isFormed() && l.bounds.intersects(box);
    }

    int mask(BlockPos pos) {
        var l = layout;
        if (l == null || !l.bounds.contains(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5) || !machine.isFormed()
                || machine.getHolder().self().isRemoved() || HarmonyCollision.INSTANCE == null) return 0;
        long cell = l.placement.localCell(pos);
        return l.masks[HarmonyCollision.INSTANCE.mask(BlockPos.getX(cell), BlockPos.getY(cell), BlockPos.getZ(cell),
                machine.getLevel().getGameTime())];
    }
}

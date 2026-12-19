package com.gtl.enhancedcore.client.renderer.machine;

import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer.Axes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Map;
import java.util.WeakHashMap;

/** Cache only short-lived light/obstruction results. Never hold the owner or force a neighboring chunk to load. */
final class UhvClearance {
    private static final Map<BlockEntity, UhvClearance> SAMPLES = new WeakHashMap<>();
    private final UhvModel model;
    private final Axes axes;
    private final int[] values;
    private final long[] until;
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private final Map<UhvPyrolyseMounts.Group, MountStatus> mounts = new java.util.IdentityHashMap<>();
    private record MountStatus(long time, boolean clear) {}

    private UhvClearance(UhvModel model, Axes axes) {
        this.model = model;
        this.axes = axes;
        values = new int[model.cells().length];
        until = new long[values.length];
        java.util.Arrays.fill(until, Long.MIN_VALUE);
    }

    static UhvClearance of(BlockEntity owner, UhvModel model, Axes axes) {
        var cached = SAMPLES.get(owner);
        if (cached == null || cached.model != model || !cached.axes.equals(axes)) {
            cached = new UhvClearance(model, axes);
            SAMPLES.put(owner, cached);
        }
        return cached;
    }

    private void point(BlockPos origin, int x, int y, int z) {
        probe.set(origin.getX() + (int) axes.x(x,y,z), origin.getY() + (int) axes.y(x,y,z),
                origin.getZ() + (int) axes.z(x,y,z));
    }

    boolean mounted(BlockEntity owner, UhvPyrolyseMounts.Group group) {
        if (group == null) return true;
        var level = owner.getLevel();
        if (level == null) return false;
        long now = level.getGameTime();
        var cached = mounts.get(group);
        if (cached == null || now < cached.time() || now - cached.time() >= 5) {
            cached = new MountStatus(now, group.clear(owner, axes));
            mounts.put(group, cached);
        }
        return cached.clear();
    }

    int light(BlockEntity owner, int[] cells, int fallback) {
        var level = owner.getLevel();
        if (level == null) return -1;
        long now = level.getGameTime();
        int result = fallback;
        for (int i = 0; i < cells.length; i++) {
            int index = cells[i];
            if (now >= until[index] || until[index] - now > 10L || i == 0 && values[index] == -2) {
                var cell = model.cells()[index];
                point(owner.getBlockPos(), cell.getX(), cell.getY(), cell.getZ());
                if (!level.hasChunkAt(probe) || !level.getBlockState(probe).isAir()) values[index] = -1;
                else values[index] = i == 0 ? LevelRenderer.getLightColor(level, probe) : -2;
                until[index] = now + 5 + (index & 3);
            }
            if (values[index] == -1) return -1;
            if (i == 0) result = values[index];
        }
        return result;
    }
}

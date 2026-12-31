package com.gtl.enhancedcore.client.machineaudio;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** One mono source per plant. Large shells pull its apparent origin towards nearby machinery. */
final class MachineField {
    private static final int[][] ROOT = {{0, 0, 0}};

    private static final class Layouts {
        static final Map<String, int[][]> ALL = read();

        private static Map<String, int[][]> read() {
            try (var stream = MachineField.class.getResourceAsStream("/assets/gtl_enhancedcore/machine_acoustics.json")) {
                if (stream == null) return Collections.emptyMap();
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    return new Gson().fromJson(reader, new TypeToken<Map<String, int[][]>>() {}.getType());
                }
            } catch (IOException ex) {
                return Collections.emptyMap();
            }
        }
    }

    private Direction front, up;
    private boolean flipped;
    private BlockPos[] parts;
    private int[][] layout;
    private double[] points;
    double x, y, z;

    private void locate(MetaMachine machine) {
        var pos = machine.getPos();
        if (!(machine instanceof MultiblockControllerMachine multi)) {
            if (points == null) points = new double[] {pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5};
            return;
        }
        if (layout == null) {
            var id = multi.getDefinition().getId();
            layout = id.getNamespace().equals("gtl_enhancedcore") || MachineOverrideConfig.current().replaceOriginalStructures()
                    ? Layouts.ALL.getOrDefault(id.getPath(), ROOT) : ROOT;
        }
        if (points != null && front == multi.getFrontFacing() && up == multi.getUpwardsFacing()
                && flipped == multi.isFlipped() && parts == multi.getPartPositions()) return;
        front = multi.getFrontFacing();
        up = multi.getUpwardsFacing();
        flipped = multi.isFlipped();
        parts = multi.getPartPositions();
        // Repeatable and third-party layouts use their synchronized hatch locations.
        int extra = (layout == ROOT && parts != null) ? Math.min(64, parts.length) : 0;
        points = new double[(layout.length + extra) * 3];
        int i = 0;
        for (int[] p : layout) {
            i = add(i, project(pos, p, front, up, flipped));
        }
        for (int j = 0; j < extra; j++) {
            var part = parts[j * parts.length / extra];
            i = add(i, part == null ? pos : part);
        }
    }

    static BlockPos project(BlockPos pos, int[] p, Direction front, Direction up, boolean flipped) {
        var left = RelativeDirection.LEFT.getRelativeFacing(front, up, flipped);
        // GT 1.4.4 BlockPattern reverses the transverse axis for downward controllers.
        if (front == Direction.DOWN) left = left.getOpposite();
        var above = RelativeDirection.UP.getRelativeFacing(front, up, flipped);
        return pos.relative(left, p[0]).relative(above, p[1]).relative(front, p[2]);
    }

    private int add(int i, BlockPos pos) {
        points[i++] = pos.getX() + .5;
        points[i++] = pos.getY() + .5;
        points[i++] = pos.getZ() + .5;
        return i;
    }

    float gain(MetaMachine machine, Vec3 ear, int reach) {
        locate(machine);
        double limit = reach * reach;
        double nearest = limit, total = 0;
        x = y = z = 0;
        for (int i = 0; i < points.length; i += 3) {
            double d = ear.distanceToSqr(points[i], points[i + 1], points[i + 2]);
            if (d >= limit) continue;
            nearest = Math.min(nearest, d);
            double w = (1 - d / limit) / (25 + d);
            w *= w;
            x += points[i] * w;
            y += points[i + 1] * w;
            z += points[i + 2] * w;
            total += w;
        }
        if (total == 0) return 0;
        x /= total;
        y /= total;
        z /= total;
        double t = Math.max(0, (Math.sqrt(nearest) - 1.75) / (reach - 1.75));
        return (float) ((1 - t) * (1 - t) * (1 + .7 * t));
    }
}

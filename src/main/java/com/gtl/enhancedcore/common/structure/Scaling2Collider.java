// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class Scaling2Collider {
    private static final int FRAMES = 337;
    private static final float[][] TRACKS = new float[5][337];
    static final List<Map<Long, List<Scaling2Collider.Box>>> GROUPS = read();

    static float translation(int group, float frame) {
        if (GROUPS.isEmpty()) {
            return 0.0F;
        } else {
            int i = Math.clamp((long)((int)frame), 0, 335);
            return TRACKS[group][i] + Math.clamp(frame - i, 0.0F, 1.0F) * (TRACKS[group][i + 1] - TRACKS[group][i]);
        }
    }

    private static int cell(double a) {
        return (int)Math.floor(a + 0.5);
    }

    static List<Map<Long, List<Scaling2Collider.Box>>> read() {
        try {
            ArrayList var15;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Scaling2Collider.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/space_scaling_instrument.ssc2.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1397965618 || in.readUnsignedShort() != 5 || in.readUnsignedShort() != 337) {
                    throw new IOException("invalid SS-2 collision");
                }

                for (float[] track : TRACKS) {
                    for (int f = 0; f < 337; f++) {
                        float x = in.readFloat();
                        float y = in.readFloat();
                        float z = in.readFloat();
                        if (x != 0.0F || z != 0.0F || !Float.isFinite(y) || Math.abs(y) > 4.01) {
                            throw new IOException("Invalid SS-2 track");
                        }

                        track[f] = y;
                    }
                }

                ArrayList<Map<Long, List<Scaling2Collider.Box>>> groups = new ArrayList<>();

                for (int g = 0; g < 5; g++) {
                    Map<Long, List<Scaling2Collider.Box>> index = new HashMap<>();
                    int count = in.readInt();
                    if (count <= 0 || count > 300000) {
                        throw new IOException("invalid SS-2 collider count");
                    }

                    for (int i = 0; i < count; i++) {
                        Scaling2Collider.Box b = new Scaling2Collider.Box(
                            in.readShort() / 128.0F,
                            in.readShort() / 128.0F,
                            in.readShort() / 128.0F,
                            in.readShort() / 128.0F,
                            in.readShort() / 128.0F,
                            in.readShort() / 128.0F
                        );

                        for (int x = cell(b.x); x <= cell(Math.nextDown(b.X)); x++) {
                            for (int y = cell(b.y); y <= cell(Math.nextDown(b.Y)); y++) {
                                for (int z = cell(b.z); z <= cell(Math.nextDown(b.Z)); z++) {
                                    index.computeIfAbsent(BlockPos.asLong(x, y, z), k -> new ArrayList<>()).add(b);
                                }
                            }
                        }
                    }

                    groups.add(index);
                }

                if (in.read() != -1) {
                    throw new IOException("trailing SS-2 collider bytes");
                }

                var15 = groups;
            }

            return var15;
        } catch (Exception var12) {
            GTLEnhancedcore.LOGGER.warn("SS-2 solid shapes unavailable", var12);
            return List.of();
        }
    }

    static VoxelShape shape(Placement p, BlockPos pos, int x, int y, int z, float[] weights) {
        VoxelShape result = Shapes.empty();
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        Matrix4f basis = p.basis();

        for (int g = 0; g < GROUPS.size(); g++) {
            float dy = Scaling2Site.offset(g, weights);
            int bx = (int)Math.floor(y - dy);

            for (int cell = bx; cell <= bx + 1; cell++) {
                List<Scaling2Collider.Box> boxes = GROUPS.get(g).get(BlockPos.asLong(x, cell, z));
                if (boxes != null) {
                    for (Scaling2Collider.Box b : boxes) {
                        float ax = Math.max(-0.5F, b.x - x);
                        float ay = Math.max(-0.5F, b.y + dy - y);
                        float az = Math.max(-0.5F, b.z - z);
                        float ex = Math.min(0.5F, b.X - x);
                        float ey = Math.min(0.5F, b.Y + dy - y);
                        float ez = Math.min(0.5F, b.Z - z);
                        if (!(ax >= ex) && !(ay >= ey) && !(az >= ez)) {
                            basis.transformAab(lo.set(ax, ay, az), hi.set(ex, ey, ez), lo, hi);
                            VoxelShape part = Shapes.box(lo.x + 0.5, lo.y + 0.5, lo.z + 0.5, hi.x + 0.5, hi.y + 0.5, hi.z + 0.5);
                            result = Shapes.joinUnoptimized(result, part, BooleanOp.OR);
                        }
                    }
                }
            }
        }

        return result.isEmpty() ? null : result.optimize();
    }

    record Box(float x, float y, float z, float X, float Y, float Z) {
    }
}

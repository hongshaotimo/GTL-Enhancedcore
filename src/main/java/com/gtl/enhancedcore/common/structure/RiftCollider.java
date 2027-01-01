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

final class RiftCollider {
    static final List<Map<Long, List<RiftCollider.Box>>> GROUPS = read();

    private static int cell(double a) {
        return (int)Math.floor(a + 0.5);
    }

    static List<Map<Long, List<RiftCollider.Box>>> read() {
        try {
            ArrayList var13;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                RiftCollider.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/skeleton_shift_rift_engine.rsc.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1381188401) {
                    throw new IOException("invalid SR collision");
                }

                ArrayList<Map<Long, List<RiftCollider.Box>>> groups = new ArrayList<>();

                for (int g = 0; g < 7; g++) {
                    Map<Long, List<RiftCollider.Box>> index = new HashMap<>();
                    int count = in.readInt();
                    if (count <= 0 || count > 150000) {
                        throw new IOException("invalid SR collider count");
                    }

                    for (int i = 0; i < count; i++) {
                        RiftCollider.Box b = new RiftCollider.Box(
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
                    throw new IOException("trailing SR collider bytes");
                }

                var13 = groups;
            }

            return var13;
        } catch (Exception var12) {
            GTLEnhancedcore.LOGGER.warn("SR-1.1 solid shapes unavailable", var12);
            return List.of();
        }
    }

    static VoxelShape shape(Placement p, BlockPos pos, int x, int y, int z, float[] weights) {
        VoxelShape result = Shapes.empty();
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        Matrix4f basis = p.basis();

        for (int g = 0; g < GROUPS.size(); g++) {
            float dx = RiftSite.offset(g, weights);
            int bx = (int)Math.floor(x - dx);

            for (int cell = bx; cell <= bx + 1; cell++) {
                List<RiftCollider.Box> boxes = GROUPS.get(g).get(BlockPos.asLong(cell, y, z));
                if (boxes != null) {
                    for (RiftCollider.Box b : boxes) {
                        float ax = Math.max(-0.5F, b.x + dx - x);
                        float ay = Math.max(-0.5F, b.y - y);
                        float az = Math.max(-0.5F, b.z - z);
                        float ex = Math.min(0.5F, b.X + dx - x);
                        float ey = Math.min(0.5F, b.Y - y);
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

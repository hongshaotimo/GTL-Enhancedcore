// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class Aep1Collider {
    private static final String PATH = "/data/gtl_enhancedcore/structures/collision/atomic_energy_excitation_plant.aec1.gz";

    private static Aep1Collider.Part[] read() {
        try {
            Aep1Collider.Part[] var18;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Aep1Collider.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/atomic_energy_excitation_plant.aec1.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1095058225) {
                    throw new IOException("Bad AEP-1 hull header");
                }

                Aep1Collider.Part[] parts = new Aep1Collider.Part[4];
                int[] limit = new int[]{42000, 12000, 12000, 12000};
                int count = 0;

                for (int g = 0; g < 4; g++) {
                    int n = in.readInt();
                    if (n < 1 || n > limit[g]) {
                        throw new IOException("Bad AEP-1 hull size");
                    }

                    Long2ObjectOpenHashMap<long[]> cells = new Long2ObjectOpenHashMap<>(n);
                    int k = 0;

                    while (k < n) {
                        int x = in.readShort();
                        int y = in.readShort();
                        int z = in.readShort();
                        if (Math.abs(x) <= 43 && y >= 20 && y <= 56 && Math.abs(z) <= 18) {
                            long[] row = new long[8];
                            long found = 0L;

                            for (int f = 0; f < 8; f++) {
                                row[f] = in.readLong();
                                found |= row[f];
                            }

                            if (found != 0L && cells.put(BlockPos.asLong(x, y, z), row) == null) {
                                k++;
                                continue;
                            }

                            throw new IOException("Bad AEP-1 hull mask");
                        }

                        throw new IOException("Bad AEP-1 hull coordinate");
                    }

                    parts[g] = new Aep1Collider.Part(cells);
                    count += n;
                }

                if (in.read() != -1) {
                    throw new IOException("Unexpected AEP-1 hull footer");
                }

                GTLEnhancedcore.LOGGER.info("AEP-1 collision ready: {} sparse cells", count);
                var18 = parts;
            }

            return var18;
        } catch (Exception var17) {
            GTLEnhancedcore.LOGGER.warn("AEP-1 collision unavailable, leaving original block model", var17);
            return null;
        }
    }

    public static void warm() {
        CompletableFuture<Aep1Collider.Part[]> task = Aep1Collider.Loader.DATA;
    }

    public static boolean ready() {
        return Aep1Collider.Loader.DATA.getNow(null) != null;
    }

    static VoxelShape shape(Placement placement, int x, int y, int z, Aep1Clock.Frame f) {
        if (Math.abs(x) <= 43 && y >= 20 && y <= 56 && Math.abs(z) <= 18) {
            Aep1Collider.Part[] data = Aep1Collider.Loader.DATA.getNow(null);
            if (data == null) {
                return null;
            } else {
                long[] fixed = data[0].get(x, y, z);
                int group = x < -10 ? 1 : (x > 10 ? 3 : 2);
                float slide = Aep1Pose.offsetX(group, f);
                int src = (int)Math.floor(x - slide);
                long[] a = null;
                long[] b = null;
                if (Math.abs(x - (group - 2) * 20) <= 7 && y >= 21 && y <= 55 && Math.abs(z) <= 15) {
                    a = data[group].get(src, y, z);
                    if (src + slide != x) {
                        b = data[group].get(src + 1, y, z);
                    }
                }

                if (fixed == null && a == null && b == null) {
                    return null;
                } else {
                    Vector3f lo = new Vector3f();
                    Vector3f hi = new Vector3f();
                    Matrix4f basis = placement.basis();
                    VoxelShape shape = Shapes.empty();
                    if (fixed != null) {
                        shape = emit(shape, fixed, 0.0F, basis, lo, hi);
                    }

                    if (a != null) {
                        shape = emit(shape, a, src - x + slide, basis, lo, hi);
                    }

                    if (b != null) {
                        shape = emit(shape, b, src + 1 - x + slide, basis, lo, hi);
                    }

                    return shape.isEmpty() ? null : shape;
                }
            }
        } else {
            return null;
        }
    }

    private static VoxelShape emit(VoxelShape shape, long[] rows, float shift, Matrix4f basis, Vector3f lo, Vector3f hi) {
        int y0 = 0;

        while (y0 < 8) {
            int y1 = y0 + 1;

            while (y1 < 8 && rows[y0] == rows[y1]) {
                y1++;
            }

            long plane = rows[y0];
            int z0 = 0;

            while (z0 < 8 && plane != 0L) {
                int row = (int)(plane >>> z0 * 8) & 0xFF;
                int z1 = z0 + 1;

                while (z1 < 8 && ((int)(plane >>> z1 * 8) & 0xFF) == row) {
                    z1++;
                }

                while (row != 0) {
                    int x0 = Integer.numberOfTrailingZeros(row);
                    int x1 = x0 + Integer.numberOfTrailingZeros(~(row >>> x0));
                    row &= ~((1 << x1) - 1);
                    float xa = Math.max(-0.5F, x0 * 0.125F - 0.5F + shift);
                    float xb = Math.min(0.5F, x1 * 0.125F - 0.5F + shift);
                    if (!(xa >= xb)) {
                        basis.transformAab(lo.set(xa, y0 * 0.125F - 0.5F, z0 * 0.125F - 0.5F), hi.set(xb, y1 * 0.125F - 0.5F, z1 * 0.125F - 0.5F), lo, hi);
                        shape = Shapes.joinUnoptimized(
                            shape, Shapes.box(lo.x + 0.5, lo.y + 0.5, lo.z + 0.5, hi.x + 0.5, hi.y + 0.5, hi.z + 0.5), BooleanOp.OR
                        );
                    }
                }

                z0 = z1;
            }

            y0 = y1;
        }

        return shape;
    }

    private static final class Loader {
        static final CompletableFuture<Aep1Collider.Part[]> DATA = CompletableFuture.supplyAsync(Aep1Collider::read);
    }

    private record Part(Long2ObjectOpenHashMap<long[]> cells) {
        long[] get(int x, int y, int z) {
            return this.cells.get(BlockPos.asLong(x, y, z));
        }
    }
}

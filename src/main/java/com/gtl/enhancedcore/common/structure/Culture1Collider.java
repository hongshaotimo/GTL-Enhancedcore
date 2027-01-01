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

public final class Culture1Collider {
    private static final String PATH = "/data/gtl_enhancedcore/structures/collision/huge_incubator.hic1.gz";

    public static void warm() {
        CompletableFuture<Culture1Collider.Part[]> started = Culture1Collider.Loader.DATA;
    }

    public static boolean ready() {
        return Culture1Collider.Loader.DATA.getNow(null) != null;
    }

    private static Culture1Collider.Part[] read() {
        try {
            Culture1Collider.Part[] var17;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Culture1Collider.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/huge_incubator.hic1.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1212760881) {
                    throw new IOException("Invalid HI-1 hull header");
                }

                Culture1Collider.Part[] data = new Culture1Collider.Part[3];
                int total = 0;

                for (int g = 0; g < 3; g++) {
                    int n = in.readInt();
                    if (n <= 0 || n > 42000) {
                        throw new IOException("Invalid HI-1 hull cell count");
                    }

                    Long2ObjectOpenHashMap<long[]> cells = new Long2ObjectOpenHashMap<>(n);
                    int i = 0;

                    while (i < n) {
                        int x = in.readShort();
                        int y = in.readShort();
                        int z = in.readShort();
                        if (Math.abs(x) <= 29 && Math.abs(y) <= 32 && Math.abs(z) <= 29) {
                            long[] mask = new long[8];
                            long any = 0L;

                            for (int j = 0; j < 8; j++) {
                                mask[j] = in.readLong();
                                any |= mask[j];
                            }

                            if (any != 0L && cells.put(BlockPos.asLong(x, y, z), mask) == null) {
                                i++;
                                continue;
                            }

                            throw new IOException("Invalid HI-1 hull mask");
                        }

                        throw new IOException("Invalid HI-1 hull coordinate");
                    }

                    data[g] = new Culture1Collider.Part(cells);
                    total += n;
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing HI-1 hull bytes");
                }

                GTLEnhancedcore.LOGGER.info("HI-1 loaded {} solid hull cells off-thread", total);
                var17 = data;
            }

            return var17;
        } catch (Exception var16) {
            GTLEnhancedcore.LOGGER.warn("HI-1 hull unavailable, leaving structure blocks", var16);
            return null;
        }
    }

    private static boolean consider(int g, int x, int y, int z) {
        int r = g == 1 ? 11 : 15;
        return Math.abs(x) <= r && Math.abs(z) <= r && (g == 1 ? y >= 20 && y <= 26 : y >= -25 && y <= -20);
    }

    private static double sub(int i) {
        return (i + 0.5) * 0.125 - 0.5;
    }

    private static int sample(double point) {
        return (int)Math.floor((point + 0.5) * 8.0);
    }

    private static long[] append(Culture1Collider.Part p, long[] mask, int x, int y, int z, int group, double phase) {
        int var28 = x - Culture1Pose.x(group);
        int var29 = z - Culture1Pose.z(group);
        if (phase == 0.0) {
            long[] add = p.get(var28, y, var29);
            if (add == null) {
                return mask;
            } else if (mask == null) {
                return add;
            } else {
                for (int h = 0; h < 8; h++) {
                    mask[h] |= add[h];
                }

                return mask;
            }
        } else {
            double theta = Culture1Pose.angle(group, phase);
            double s = Math.sin(theta);
            double c = Math.cos(theta);

            for (int v = 0; v < 8; v++) {
                for (int u = 0; u < 8; u++) {
                    double a = var28 + sub(u);
                    double b = var29 + sub(v);
                    int q = sample(c * a - s * b);
                    int r = sample(s * a + c * b);
                    long[] src = p.get(q >> 3, y, r >> 3);
                    if (src != null) {
                        if (mask == null) {
                            mask = new long[8];
                        }

                        long from = 1L << (r & 7) * 8 + (q & 7);
                        long to = 1L << v * 8 + u;

                        for (int h = 0; h < 8; h++) {
                            if ((src[h] & from) != 0L) {
                                mask[h] |= to;
                            }
                        }
                    }
                }
            }

            return mask;
        }
    }

    static VoxelShape shape(Placement p, int x, int y, int z, Culture1Clock.Frame f) {
        Culture1Collider.Part[] data = Culture1Collider.Loader.DATA.getNow(null);
        if (data == null) {
            return null;
        } else {
            long[] fixed = data[0].get(x, y, z);
            long[] mask = fixed;

            for (int g = 1; g <= 2; g++) {
                if (consider(g, x, y, z)) {
                    if (mask != null) {
                        mask = (long[])mask.clone();
                    }

                    mask = append(data[g], mask, x, y, z, g, f.phase());
                }
            }

            if (mask == null) {
                return null;
            } else {
                VoxelShape result = Shapes.empty();
                Vector3f lo = new Vector3f();
                Vector3f hi = new Vector3f();
                Matrix4f basis = p.basis();
                int y0 = 0;

                while (y0 < 8) {
                    int y1 = y0 + 1;

                    while (y1 < 8 && mask[y0] == mask[y1]) {
                        y1++;
                    }

                    long plane = mask[y0];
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
                            basis.transformAab(
                                lo.set(x0 * 0.125F - 0.5F, y0 * 0.125F - 0.5F, z0 * 0.125F - 0.5F),
                                hi.set(x1 * 0.125F - 0.5F, y1 * 0.125F - 0.5F, z1 * 0.125F - 0.5F),
                                lo,
                                hi
                            );
                            result = Shapes.joinUnoptimized(
                                result, Shapes.box(lo.x + 0.5, lo.y + 0.5, lo.z + 0.5, hi.x + 0.5, hi.y + 0.5, hi.z + 0.5), BooleanOp.OR
                            );
                        }

                        z0 = z1;
                    }

                    y0 = y1;
                }

                return result.isEmpty() ? null : result;
            }
        }
    }

    private static final class Loader {
        static final CompletableFuture<Culture1Collider.Part[]> DATA = CompletableFuture.supplyAsync(Culture1Collider::read);
    }

    private record Part(Long2ObjectOpenHashMap<long[]> cells) {
        long[] get(int x, int y, int z) {
            return this.cells.get(BlockPos.asLong(x, y, z));
        }
    }
}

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

public final class NeutronAna2Collider {
    private static final String PATH = "/data/gtl_enhancedcore/structures/collision/advanced_neutron_activator.anc2.gz";

    private static NeutronAna2Collider.Part[] read() {
        try {
            NeutronAna2Collider.Part[] var18;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                NeutronAna2Collider.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/advanced_neutron_activator.anc2.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1095648050) {
                    throw new IOException("Bad ANA-2 hull header");
                }

                NeutronAna2Collider.Part[] parts = new NeutronAna2Collider.Part[3];
                int[] limit = new int[]{120000, 32000, 32000};
                int count = 0;

                for (int g = 0; g < 3; g++) {
                    int n = in.readInt();
                    if (n < 1 || n > limit[g]) {
                        throw new IOException("Bad ANA-2 hull size");
                    }

                    Long2ObjectOpenHashMap<long[]> cells = new Long2ObjectOpenHashMap<>(n);
                    int k = 0;

                    while (k < n) {
                        int x = in.readShort();
                        int y = in.readShort();
                        int z = in.readShort();
                        if (x >= -31 && x <= 31 && y >= 28 && y <= 165 && z >= -31 && z <= 31) {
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

                            throw new IOException("Bad ANA-2 hull mask");
                        }

                        throw new IOException("Bad ANA-2 hull coordinate");
                    }

                    parts[g] = new NeutronAna2Collider.Part(cells);
                    count += n;
                }

                if (in.read() != -1) {
                    throw new IOException("Unexpected ANA-2 hull footer");
                }

                GTLEnhancedcore.LOGGER.info("ANA-2 collision ready: {} sparse cells", count);
                var18 = parts;
            }

            return var18;
        } catch (Exception var17) {
            GTLEnhancedcore.LOGGER.warn("ANA-2 collision unavailable, leaving original block model", var17);
            return null;
        }
    }

    public static void warm() {
        CompletableFuture<NeutronAna2Collider.Part[]> task = NeutronAna2Collider.Loader.DATA;
    }

    public static boolean ready() {
        return NeutronAna2Collider.Loader.DATA.getNow(null) != null;
    }

    private static long[] add(long[] base, NeutronAna2Collider.Part part, int x, int y, int z, double slide) {
        int bins = (int)Math.round(slide * 8.0);
        int start = y * 8 - bins;
        int y0 = Math.floorDiv(start, 8);
        int k = Math.floorMod(start, 8);
        long[] first = part.get(x, y0, z);
        long[] second = k == 0 ? null : part.get(x, y0 + 1, z);
        if (first == null && second == null) {
            return base;
        } else if (base == null && k == 0) {
            return first;
        } else {
            long[] joined = base == null ? new long[8] : (long[])base.clone();

            for (int i = 0; i < 8; i++) {
                int offset = i + k;
                long[] segment = offset < 8 ? first : second;
                if (segment != null) {
                    joined[i] |= segment[offset & 7];
                }
            }

            return joined;
        }
    }

    static VoxelShape shape(Placement p, int x, int y, int z, NeutronAna2Clock.Frame f) {
        if (y >= 28 && y <= 165 && Math.abs(x) <= 30 && Math.abs(z) <= 30) {
            NeutronAna2Collider.Part[] data = NeutronAna2Collider.Loader.DATA.getNow(null);
            if (data == null) {
                return null;
            } else {
                long[] rows = data[0].get(x, y, z);
                if (Math.abs(x) <= 16 && Math.abs(z) <= 16) {
                    if (y >= 32 && y <= 49) {
                        rows = add(rows, data[1], x, y, z, NeutronAna2Pose.offsetY(1, f));
                    } else if (y >= 147 && y <= 161) {
                        rows = add(rows, data[2], x, y, z, NeutronAna2Pose.offsetY(2, f));
                    }
                }

                if (rows == null) {
                    return null;
                } else {
                    Vector3f lo = new Vector3f();
                    Vector3f hi = new Vector3f();
                    Matrix4f basis = p.basis();
                    VoxelShape shape = Shapes.empty();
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
                                basis.transformAab(
                                    lo.set(x0 * 0.125F - 0.5F, y0 * 0.125F - 0.5F, z0 * 0.125F - 0.5F),
                                    hi.set(x1 * 0.125F - 0.5F, y1 * 0.125F - 0.5F, z1 * 0.125F - 0.5F),
                                    lo,
                                    hi
                                );
                                shape = Shapes.joinUnoptimized(
                                    shape, Shapes.box(lo.x + 0.5, lo.y + 0.5, lo.z + 0.5, hi.x + 0.5, hi.y + 0.5, hi.z + 0.5), BooleanOp.OR
                                );
                            }

                            z0 = z1;
                        }

                        y0 = y1;
                    }

                    return shape.isEmpty() ? null : shape;
                }
            }
        } else {
            return null;
        }
    }

    private static final class Loader {
        static final CompletableFuture<NeutronAna2Collider.Part[]> DATA = CompletableFuture.supplyAsync(NeutronAna2Collider::read);
    }

    private record Part(Long2ObjectOpenHashMap<long[]> cells) {
        long[] get(int x, int y, int z) {
            return this.cells.get(BlockPos.asLong(x, y, z));
        }
    }
}

// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.LoggerFactory;

public final class Te1Collider {
    private static final int D = 8;
    private static final int EDGE = 240;
    private static final int TALL = 264;

    private Te1Collider() {
    }

    public static void warm() {
        Te1Pose.warm();
        CompletableFuture<Te1Collider.Part[]> started = Te1Collider.Load.DATA;
    }

    public static boolean ready() {
        return Te1Collider.Load.DATA.getNow(null) != null && Te1Pose.ready();
    }

    private static int cell(double a) {
        return (int)Math.floor(a + 0.5);
    }

    private static int first(int q, int offset) {
        return (int)Math.ceil(8.0 * (q / 128.0 + offset) - 0.5);
    }

    private static Te1Collider.Part[] read() {
        long start = System.nanoTime();

        try {
            Te1Collider.Part[] var24;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Te1Collider.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/titan_crip_earthbore.tec1.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1413825329) {
                    throw new IOException("Invalid TE-1 collision header");
                }

                Te1Collider.Part[] parts = new Te1Collider.Part[4];
                int boxes = 0;
                int cells = 0;

                for (int g = 0; g < 4; g++) {
                    int n = in.readInt();
                    if (n < 1 || n > 350000) {
                        throw new IOException("TE-1 hull count");
                    }

                    short[] raw = new short[6 * n];
                    Long2ObjectOpenHashMap<IntArrayList> spans = g < 2 ? new Long2ObjectOpenHashMap<>() : null;
                    BitSet rotated = g >= 2 ? new BitSet(15206400) : null;

                    for (int i = 0; i < raw.length; i += 6) {
                        for (int v = 0; v < 6; v++) {
                            raw[i + v] = in.readShort();
                        }

                        if (raw[i] >= raw[i + 3] || raw[i + 1] >= raw[i + 4] || raw[i + 2] >= raw[i + 5]) {
                            throw new IOException("TE-1 unordered hull");
                        }

                        if (g < 2) {
                            for (int x = cell(raw[i] / 128.0); x <= cell((raw[i + 3] - 0.001) / 128.0); x++) {
                                for (int y = cell(raw[i + 1] / 128.0); y <= cell((raw[i + 4] - 0.001) / 128.0); y++) {
                                    for (int z = cell(raw[i + 2] / 128.0); z <= cell((raw[i + 5] - 0.001) / 128.0); z++) {
                                        spans.computeIfAbsent(BlockPos.asLong(x, y, z), k -> new IntArrayList(4)).add(i);
                                    }
                                }
                            }
                        } else {
                            int x0 = first(raw[i], 15);
                            int y0 = first(raw[i + 1], 1);
                            int z0 = first(raw[i + 2], 15);
                            int x1 = first(raw[i + 3], 15);
                            int y1 = first(raw[i + 4], 1);
                            int z1 = first(raw[i + 5], 15);
                            if (x0 < 0 || y0 < 0 || z0 < 0 || x1 > 240 || y1 > 264 || z1 > 240) {
                                throw new IOException("TE-1 moving hull escaped grid");
                            }

                            for (int y = y0; y < y1; y++) {
                                for (int z = z0; z < z1; z++) {
                                    int row = (y * 240 + z) * 240;
                                    rotated.set(row + x0, row + x1);
                                }
                            }
                        }
                    }

                    parts[g] = new Te1Collider.Part(g < 2 ? raw : null, spans, rotated);
                    boxes += n;
                    if (spans != null) {
                        cells += spans.size();
                    }
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing TE-1 collision bytes");
                }

                LoggerFactory.getLogger("gtl_enhancedcore/TE-1")
                    .info(
                        "TE-1 loaded {} solid spans, {} static indexed cells and two rotation grids off-thread in {} ms",
                        new Object[]{boxes, cells, (System.nanoTime() - start) / 1000000L}
                    );
                var24 = parts;
            }

            return var24;
        } catch (RuntimeException | IOException var23) {
            LoggerFactory.getLogger("gtl_enhancedcore/TE-1").warn("TE-1 hull unavailable; using native blocks", var23);
            return null;
        }
    }

    static VoxelShape shape(Placement p, int x, int y, int z, Te1Collider.Pose f) {
        Te1Collider.Part[] groups = Te1Collider.Load.DATA.getNow(null);
        if (groups != null && Te1Pose.ready()) {
            VoxelShape result = Shapes.empty();
            Matrix4f basis = p.basis();

            for (int g = 0; g < 2; g++) {
                float dy = g == 0 ? 0.0F : f.lift;
                if (g != 1 || Math.abs(x) <= 14 && Math.abs(z) <= 14 && !(y < 30.0F + dy) && !(y > 56.0F + dy)) {
                    int by = (int)Math.floor(y - dy);
                    int end = (int)Math.ceil(y - dy);
                    Te1Collider.Part h = groups[g];
                    short[] b = h.spans;

                    for (int iy = by; iy <= end; iy++) {
                        IntArrayList ll = h.cells.get(BlockPos.asLong(x, iy, z));
                        if (ll != null) {
                            for (int k = 0; k < ll.size(); k++) {
                                int i = ll.getInt(k);
                                result = join(
                                    result,
                                    basis,
                                    b[i] / 128.0F - x,
                                    b[i + 1] / 128.0F + dy - y,
                                    b[i + 2] / 128.0F - z,
                                    b[i + 3] / 128.0F - x,
                                    b[i + 4] / 128.0F + dy - y,
                                    b[i + 5] / 128.0F - z
                                );
                            }
                        }
                    }
                }
            }

            double dy = y - f.lift;
            if (!(x * x + z * z > 225.0) && !(dy < -0.5) && !(dy > 31.5)) {
                int[] columns = new int[128];
                Arrays.fill(columns, -1);

                for (int gx = 2; gx < 4; gx++) {
                    for (int iz = 0; iz < 8; iz++) {
                        for (int ix = 0; ix < 8; ix++) {
                            double px = x - 0.5 + (ix + 0.5) / 8.0;
                            double pz = z - 0.5 + (iz + 0.5) / 8.0;
                            double c = f.cos[gx];
                            double s = f.sin[gx];
                            int bx = (int)Math.floor(8.0 * (px * c - pz * s + 15.0));
                            int bz = (int)Math.floor(8.0 * (px * s + pz * c + 15.0));
                            if (bx >= 0 && bx < 240 && bz >= 0 && bz < 240) {
                                columns[((gx - 2) * 8 + iz) * 8 + ix] = bz * 240 + bx;
                            }
                        }
                    }
                }

                for (int iyx = 0; iyx < 8; iyx++) {
                    int iy0 = (int)Math.floor(8.0 * (dy + 0.5) + iyx + 0.5);
                    if (iy0 >= 0 && iy0 < 264) {
                        int base = iy0 * 240 * 240;

                        for (int iz = 0; iz < 8; iz++) {
                            int mask = 0;

                            for (int gx = 2; gx < 4; gx++) {
                                if ((gx != 2 || !(dy < 23.8)) && (gx != 3 || !(dy > 24.65))) {
                                    BitSet data = groups[gx].rotating;

                                    for (int ixx = 0; ixx < 8; ixx++) {
                                        int col = columns[((gx - 2) * 8 + iz) * 8 + ixx];
                                        if (col >= 0 && data.get(base + col)) {
                                            mask |= 1 << ixx;
                                        }
                                    }
                                }
                            }

                            for (int lo = 0; lo < 8; lo++) {
                                if ((mask & 1 << lo) != 0) {
                                    int hi = lo + 1;

                                    while (hi < 8 && (mask & 1 << hi) != 0) {
                                        hi++;
                                    }

                                    result = join(
                                        result,
                                        basis,
                                        -0.5F + lo / 8.0F,
                                        -0.5F + iyx / 8.0F,
                                        -0.5F + iz / 8.0F,
                                        -0.5F + hi / 8.0F,
                                        -0.5F + (iyx + 1) / 8.0F,
                                        -0.5F + (iz + 1) / 8.0F
                                    );
                                    lo = hi - 1;
                                }
                            }
                        }
                    }
                }

                return result.isEmpty() ? null : result.optimize();
            } else {
                return result.isEmpty() ? null : result.optimize();
            }
        } else {
            return null;
        }
    }

    private static VoxelShape join(VoxelShape old, Matrix4f basis, float a, float b, float c, float x, float y, float z) {
        float var10 = Math.max(-0.5F, a);
        float var11 = Math.max(-0.5F, b);
        float var12 = Math.max(-0.5F, c);
        float var13 = Math.min(0.5F, x);
        float var14 = Math.min(0.5F, y);
        float var15 = Math.min(0.5F, z);
        if (!(var10 >= var13) && !(var11 >= var14) && !(var12 >= var15)) {
            Vector3f lo = new Vector3f();
            Vector3f hi = new Vector3f();
            basis.transformAab(new Vector3f(var10, var11, var12), new Vector3f(var13, var14, var15), lo, hi);
            return Shapes.joinUnoptimized(old, Shapes.box(lo.x + 0.5, lo.y + 0.5, lo.z + 0.5, hi.x + 0.5, hi.y + 0.5, hi.z + 0.5), BooleanOp.OR);
        } else {
            return old;
        }
    }

    private static final class Load {
        static final CompletableFuture<Te1Collider.Part[]> DATA = CompletableFuture.supplyAsync(Te1Collider::read);
    }

    private record Part(short[] spans, Long2ObjectOpenHashMap<IntArrayList> cells, BitSet rotating) {
    }

    static final class Pose {
        final float lift;
        final float[] cos = new float[4];
        final float[] sin = new float[4];

        Pose(Te1Clock.State s) {
            this.lift = Te1Pose.height(s);
            Quaternionf q = new Quaternionf();

            for (int g = 2; g < 4; g++) {
                Te1Pose.rotation(g, s, q);
                this.cos[g] = 1.0F - 2.0F * q.y * q.y;
                this.sin[g] = 2.0F * q.y * q.w;
            }
        }
    }
}

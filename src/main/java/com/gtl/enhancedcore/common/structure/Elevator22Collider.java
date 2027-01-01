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

public final class Elevator22Collider {
    private static final String PATH = "/data/gtl_enhancedcore/structures/collision/space_elevator_mkii.sea2.gz";
    private static final int N = 3;
    private static final float EPS = 1.0E-5F;

    public static void warm() {
        CompletableFuture<Elevator22Collider.Part[]> started = Elevator22Collider.Loader.DATA;
    }

    public static boolean ready() {
        return Elevator22Collider.Loader.DATA.getNow(null) != null && Elevator22Clock.ready();
    }

    private static Elevator22Collider.Part[] read() {
        try {
            Elevator22Collider.Part[] var23;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Elevator22Collider.class.getResourceAsStream("/data/gtl_enhancedcore/structures/collision/space_elevator_mkii.sea2.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1397047602) {
                    throw new IOException("Invalid SE2-2 hull header");
                }

                Elevator22Collider.Part[] data = new Elevator22Collider.Part[3];
                int total = 0;

                for (int g = 0; g < 3; g++) {
                    int n = in.readInt();
                    if (n <= 0 || n > 1500000) {
                        throw new IOException("Invalid SE2-2 hull cell count");
                    }

                    Long2ObjectOpenHashMap<long[]> cells = new Long2ObjectOpenHashMap<>(n);
                    int ax = 127;
                    int ay = 127;
                    int az = 127;
                    int bx = -127;
                    int by = -127;
                    int bz = -127;
                    int i = 0;

                    while (i < n) {
                        int x = in.readShort();
                        int y = in.readShort();
                        int z = in.readShort();
                        if (Math.abs(x) <= 150 && y >= 0 && y <= 383 && Math.abs(z) <= 90) {
                            ax = Math.min(ax, x);
                            ay = Math.min(ay, y);
                            az = Math.min(az, z);
                            bx = Math.max(bx, x);
                            by = Math.max(by, y);
                            bz = Math.max(bz, z);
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

                            throw new IOException("Invalid SE2-2 hull mask");
                        }

                        throw new IOException("Invalid SE2-2 hull coordinate");
                    }

                    data[g] = new Elevator22Collider.Part(cells, ax, ay, az, bx, by, bz);
                    total += n;
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing SE2-2 hull bytes");
                }

                GTLEnhancedcore.LOGGER.info("SE2-2 loaded {} solid hull cells off-thread", total);
                var23 = data;
            }

            return var23;
        } catch (Exception var22) {
            GTLEnhancedcore.LOGGER.warn("SE2-2 hull unavailable, leaving original structure blocks", var22);
            return null;
        }
    }

    static VoxelShape shape(Placement p, int x, int y, int z, Elevator22Clock.Frame f) {
        Elevator22Collider.Part[] data = Elevator22Collider.Loader.DATA.getNow(null);
        if (data != null && Elevator22Clock.ready()) {
            Elevator22Collider.Cell b = null;

            for (int g = 0; g < 3; g++) {
                float dx = 0.0F;
                float dy = g == 0 ? 0.0F : f.p(g);
                float dz = 0.0F;
                int lx = (int)Math.floor(x - dx + 1.0E-5F);
                int ly = (int)Math.floor(y - dy + 1.0E-5F);
                int lz = (int)Math.floor(z - dz + 1.0E-5F);
                int hx = (int)Math.ceil(x - dx - 1.0E-5F);
                int hy = (int)Math.ceil(y - dy - 1.0E-5F);
                int hz = (int)Math.ceil(z - dz - 1.0E-5F);
                Elevator22Collider.Part m = data[g];
                if (m.intersects(lx, ly, lz, hx, hy, hz)) {
                    for (int iz = lz; iz <= hz; iz++) {
                        for (int iy = ly; iy <= hy; iy++) {
                            for (int ix = lx; ix <= hx; ix++) {
                                long[] mask = m.cells.get(BlockPos.asLong(ix, iy, iz));
                                if (mask != null) {
                                    if (b == null) {
                                        b = new Elevator22Collider.Cell(p);
                                    }

                                    b.add(mask, ix + dx - x, iy + dy - y, iz + dz - z);
                                }
                            }
                        }
                    }
                }
            }

            return b != null && !b.result.isEmpty() ? b.result : null;
        } else {
            return null;
        }
    }

    private static final class Cell {
        VoxelShape result = Shapes.empty();
        final Vector3f lo = new Vector3f();
        final Vector3f hi = new Vector3f();
        final Matrix4f basis;

        Cell(Placement p) {
            this.basis = p.basis();
        }

        void add(long[] mask, float dx, float dy, float dz) {
            int y0 = 0;

            while (y0 < 8) {
                int y1 = y0 + 1;

                while (y1 < 8 && mask[y0] == mask[y1]) {
                    y1++;
                }

                long plane = mask[y0];
                float yMin = Math.max(-0.5F, dy + y0 * 0.125F - 0.5F);
                float yMax = Math.min(0.5F, dy + y1 * 0.125F - 0.5F);
                int z0 = 0;

                while (z0 < 8 && plane != 0L && yMax - yMin > 1.0E-5F) {
                    int row = (int)(plane >>> z0 * 8) & 0xFF;
                    int z1 = z0 + 1;

                    while (z1 < 8 && ((int)(plane >>> z1 * 8) & 0xFF) == row) {
                        z1++;
                    }

                    float zMin = Math.max(-0.5F, dz + z0 * 0.125F - 0.5F);
                    float zMax = Math.min(0.5F, dz + z1 * 0.125F - 0.5F);

                    while (row != 0 && zMax - zMin > 1.0E-5F) {
                        int x0 = Integer.numberOfTrailingZeros(row);
                        int x1 = x0 + Integer.numberOfTrailingZeros(~(row >>> x0));
                        row &= ~((1 << x1) - 1);
                        float xMin = Math.max(-0.5F, dx + x0 * 0.125F - 0.5F);
                        float xMax = Math.min(0.5F, dx + x1 * 0.125F - 0.5F);
                        if (!(xMax - xMin <= 1.0E-5F)) {
                            this.basis.transformAab(this.lo.set(xMin, yMin, zMin), this.hi.set(xMax, yMax, zMax), this.lo, this.hi);
                            this.result = Shapes.joinUnoptimized(
                                this.result,
                                Shapes.box(this.lo.x + 0.5, this.lo.y + 0.5, this.lo.z + 0.5, this.hi.x + 0.5, this.hi.y + 0.5, this.hi.z + 0.5),
                                BooleanOp.OR
                            );
                        }
                    }

                    z0 = z1;
                }

                y0 = y1;
            }
        }
    }

    private static final class Loader {
        static final CompletableFuture<Elevator22Collider.Part[]> DATA = CompletableFuture.supplyAsync(Elevator22Collider::read);
    }

    private record Part(Long2ObjectOpenHashMap<long[]> cells, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        boolean intersects(int x, int y, int z, int w, int h, int d) {
            return x <= this.maxX && y <= this.maxY && z <= this.maxZ && w >= this.minX && h >= this.minY && d >= this.minZ;
        }
    }
}

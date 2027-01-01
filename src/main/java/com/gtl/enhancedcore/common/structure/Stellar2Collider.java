// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import it.unimi.dsi.fastutil.ints.IntArrayList;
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

public final class Stellar2Collider {
    public static void warm() {
        CompletableFuture<Stellar2Collider.Part[]> started = Stellar2Collider.Loader.DATA;
    }

    public static boolean ready() {
        Stellar2Collider.Part[] data = Stellar2Collider.Loader.DATA.getNow(null);
        return data != null && data.length == 4 && Stellar2Pose.ready();
    }

    private static int cell(double a) {
        return (int)Math.floor(a + 0.5);
    }

    private static Stellar2Collider.Part[] read() {
        long start = System.nanoTime();

        try {
            Stellar2Collider.Part[] var17;
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(
                        new GZIPInputStream(
                            Objects.requireNonNull(
                                Stellar2Collider.class
                                    .getResourceAsStream("/data/gtl_enhancedcore/structures/collision/star_ultimate_material_forge_factory.sfc2.gz")
                            )
                        )
                    )
                )) {
                if (in.readInt() != 1397113650) {
                    throw new IOException("Invalid SF-2 collision header");
                }

                Stellar2Collider.Part[] p = new Stellar2Collider.Part[4];
                int boxes = 0;
                int cells = 0;

                for (int g = 0; g < 4; g++) {
                    int n = in.readInt();
                    if (n <= 0 || n > 550000) {
                        throw new IOException("Invalid SF-2 hull count");
                    }

                    short[] spans = new short[n * 6];
                    Long2ObjectOpenHashMap<IntArrayList> index = new Long2ObjectOpenHashMap<>();

                    for (int i = 0; i < spans.length; i += 6) {
                        for (int q = 0; q < 6; q++) {
                            spans[i + q] = in.readShort();
                        }

                        if (spans[i] >= spans[i + 3] || spans[i + 1] >= spans[i + 4] || spans[i + 2] >= spans[i + 5]) {
                            throw new IOException("Invalid SF-2 hull box");
                        }

                        for (int x = cell(spans[i] / 128.0); x <= cell((spans[i + 3] - 0.001) / 128.0); x++) {
                            for (int y = cell(spans[i + 1] / 128.0); y <= cell((spans[i + 4] - 0.001) / 128.0); y++) {
                                for (int z = cell(spans[i + 2] / 128.0); z <= cell((spans[i + 5] - 0.001) / 128.0); z++) {
                                    index.computeIfAbsent(BlockPos.asLong(x, y, z), k -> new IntArrayList(4)).add(i);
                                }
                            }
                        }
                    }

                    p[g] = new Stellar2Collider.Part(spans, index);
                    boxes += n;
                    cells += index.size();
                }

                if (in.read() != -1) {
                    throw new IOException("Trailing SF-2 collision bytes");
                }

                GTLEnhancedcore.LOGGER
                    .info(
                        "SF-2 loaded {} solid spans and {} indexed cells off-thread in {} ms",
                        new Object[]{boxes, cells, (System.nanoTime() - start) / 1000000L}
                    );
                var17 = p;
            }

            return var17;
        } catch (Exception var16) {
            GTLEnhancedcore.LOGGER.warn("SF-2 hull unavailable, leaving authored blocks", var16);
            return new Stellar2Collider.Part[0];
        }
    }

    static VoxelShape shape(Placement p, int x, int y, int z, Stellar2Clock.Frame f) {
        Stellar2Collider.Part[] groups = Stellar2Collider.Loader.DATA.getNow(null);
        if (groups != null && groups.length == 4) {
            VoxelShape result = Shapes.empty();
            Vector3f lo = null;
            Vector3f hi = null;
            Matrix4f basis = null;

            for (int g = 0; g < groups.length; g++) {
                float dx = 0.0F;
                float dy = Stellar2Pose.offset(g, f);
                float dz = 0.0F;
                int bx = (int)Math.floor(x - dx);
                int by = (int)Math.floor(y - dy);
                int bz = (int)Math.floor(z - dz);
                int endX = (int)Math.ceil(x - dx);
                int endY = (int)Math.ceil(y - dy);
                int endZ = (int)Math.ceil(z - dz);
                Stellar2Collider.Part group = groups[g];
                short[] span = group.spans();

                for (int sx = bx; sx <= endX; sx++) {
                    for (int sy = by; sy <= endY; sy++) {
                        for (int sz = bz; sz <= endZ; sz++) {
                            IntArrayList list = group.cells().get(BlockPos.asLong(sx, sy, sz));
                            if (list != null) {
                                for (int k = 0; k < list.size(); k++) {
                                    int i = list.getInt(k);
                                    float ax = Math.max(-0.5F, span[i] / 128.0F + dx - x);
                                    float ay = Math.max(-0.5F, span[i + 1] / 128.0F + dy - y);
                                    float az = Math.max(-0.5F, span[i + 2] / 128.0F + dz - z);
                                    float ex = Math.min(0.5F, span[i + 3] / 128.0F + dx - x);
                                    float ey = Math.min(0.5F, span[i + 4] / 128.0F + dy - y);
                                    float ez = Math.min(0.5F, span[i + 5] / 128.0F + dz - z);
                                    if (!(ax >= ex) && !(ay >= ey) && !(az >= ez)) {
                                        if (basis == null) {
                                            basis = p.basis();
                                            lo = new Vector3f();
                                            hi = new Vector3f();
                                        }

                                        basis.transformAab(lo.set(ax, ay, az), hi.set(ex, ey, ez), lo, hi);
                                        VoxelShape part = Shapes.box(lo.x + 0.5, lo.y + 0.5, lo.z + 0.5, hi.x + 0.5, hi.y + 0.5, hi.z + 0.5);
                                        result = Shapes.joinUnoptimized(result, part, BooleanOp.OR);
                                    }
                                }
                            }
                        }
                    }
                }
            }

            return result.isEmpty() ? null : result.optimize();
        } else {
            return null;
        }
    }

    private static final class Loader {
        static final CompletableFuture<Stellar2Collider.Part[]> DATA = CompletableFuture.supplyAsync(Stellar2Collider::read);
    }

    private record Part(short[] spans, Long2ObjectOpenHashMap<IntArrayList> cells) {
    }
}

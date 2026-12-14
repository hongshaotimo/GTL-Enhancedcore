package com.gtl.enhancedcore.common.structure;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;

/** Half-block voxels, clipped to their owning block so vanilla's swept collision iterator can use them. */
final class DraconicVoxelModel {
    static final Long2ByteOpenHashMap CELLS = build();
    private DraconicVoxelModel() {}

    private static Long2ByteOpenHashMap build() {
        var cells = new Long2ByteOpenHashMap();
        // Exact half-cell samples of the union of the closed Blender frame parts, including dock dressings.
        String path = "/data/gtl_enhancedcore/collision/draconic.dcv.gz";
        try (var stream = DraconicVoxelModel.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing " + path);
            try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
                if (in.readInt() != 0x44435631) throw new IOException("Invalid draconic collision map");
                for (int n = in.readInt(); n > 0; n--) {
                    cells.put(BlockPos.asLong(in.readByte(), in.readByte(), in.readByte()), in.readByte());
                }
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        // The moving bands retain a rotation-invariant collision hull.
        for (var ring : DraconicModel.RINGS) {
            var basis = ring.orientation(); var inverse = ring.orientation().transpose();
            var point = new Vector3f(); var candidate = new Vector3f();
            for (int i = 0; i < DraconicModel.RING_STEPS; i++) {
                double theta = i * (2 * Math.PI / DraconicModel.RING_STEPS);
                point.set((float) Math.cos(theta)*ring.radius(), 0, (float) Math.sin(theta)*ring.radius()).mulPosition(basis);
                for (int x = low(point.x, point.x, 1.7F); x <= high(point.x, point.x, 1.7F); x++)
                    for (int y = low(point.y, point.y, 1.7F); y <= high(point.y, point.y, 1.7F); y++)
                        for (int z = low(point.z, point.z, 1.7F); z <= high(point.z, point.z, 1.7F); z++) {
                            candidate.set(center(x), center(y), center(z)).mulPosition(inverse);
                            if (Math.abs(candidate.y) > DraconicModel.RING_HEIGHT) continue;
                            double radial = Math.abs(Math.hypot(candidate.x, candidate.z) - ring.radius());
                            if (radial <= DraconicModel.RING_WIDTH && radial + Math.abs(candidate.y)
                                    <= DraconicModel.RING_WIDTH + DraconicModel.RING_HEIGHT - .11F) mark(cells, x, y, z);
                        }
            }
        }
        return cells;
    }

    private static int low(float a, float b, float margin) { return (int) Math.floor(2*(Math.min(a, b)-margin)); }
    private static int high(float a, float b, float margin) { return (int) Math.ceil(2*(Math.max(a, b)+margin)); }
    private static float center(int half) { return half*.5F+.25F; }

    private static void mark(Long2ByteMap cells, int x, int y, int z) {
        long pos = BlockPos.asLong((x+1)>>1, (y+1)>>1, (z+1)>>1);
        int bit = ((x+1)&1) | (((y+1)&1)<<1) | (((z+1)&1)<<2);
        cells.put(pos, (byte) (cells.get(pos) | 1 << bit));
    }
}

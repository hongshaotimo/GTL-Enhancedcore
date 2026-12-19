package com.gtl.enhancedcore.client.renderer.machine;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/** Fixed, controller-relative model resources. Parsing never touches a world, render system or game registry. */
record UhvModel(BlockPos[] cells, Part[] parts) {
    private static final String ROOT = "/assets/gtl_enhancedcore/models/formed/";
    private static final ConcurrentHashMap<String, CompletableFuture<UhvModel>> MODELS = new ConcurrentHashMap<>();
    private static final UhvModel EMPTY = new UhvModel(new BlockPos[0], new Part[0]);

    // state 0 shared, 1 idle, 2 working. A zero mode accepts all recipe types.
    record Part(int state, int mode, int phase, Track track, AABB box, int[] cells,
                UhvPyrolyseMounts.Group mounts, Faces[] lod) {}
    record Track(int fps, float[] frames) {}
    // Three ints per face (idle RGBA, work RGBA, illumination bits), followed by a normal and four vertices.
    record Faces(int[] paint, float[] data, boolean translucent) {
        int count() { return paint.length / 3; }
    }

    static UhvModel model(String name) {
        return MODELS.computeIfAbsent(name, key -> CompletableFuture.supplyAsync(() -> {
            try {
                return load(key);
            } catch (IOException | RuntimeException e) {
                GTLEnhancedcore.LOGGER.error("Cannot read formed model {}. Keeping the block scene.", key, e);
                return EMPTY;
            }
        })).getNow(EMPTY);
    }

    private static DataInputStream stream(String file) throws IOException {
        var raw = UhvModel.class.getResourceAsStream(ROOT + file);
        if (raw == null) throw new IOException("Missing " + file);
        try {
            return new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)));
        } catch (IOException ex) {
            raw.close();
            throw ex;
        }
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid UHV attachment data");
    }

    private static UhvModel load(String name) throws IOException {
        try (var in = stream("uhv/" + name + ".uhm.gz")) {
            check(in.readInt() == 0x55484d31);
            int count = in.readUnsignedShort(), motions = in.readUnsignedShort(), groups = in.readUnsignedShort();
            check(count <= 24000 && motions <= 256 && groups > 0 && groups <= 1500);
            var positions = new BlockPos[count];
            for (int i = 0; i < count; i++) positions[i] = new BlockPos(in.readShort(), in.readShort(), in.readShort());
            var tracks = new Track[motions + 1];
            for (int i = 1; i <= motions; i++) {
                int length = in.readUnsignedShort(), fps = in.readUnsignedShort();
                check(length > 0 && length <= 256 && fps > 0 && fps <= 96);
                float[] frames = new float[length * 12];
                for (int j = 0; j < frames.length; j++) {
                    frames[j] = in.readFloat();
                    check(Float.isFinite(frames[j]));
                }
                tracks[i] = new Track(fps, frames);
            }
            var mounts = name.equals("large_pyrolyse_oven")
                    ? UhvPyrolyseMounts.load(ROOT + "uhv/" + name + ".uhm.gz", groups) : null;
            Part[] parts = new Part[groups];
            int remaining = 180000, indices = 40000;
            for (int i = 0; i < groups; i++) {
                int state = in.readUnsignedByte(), mode = in.readUnsignedByte(), track = in.readUnsignedShort();
                int phase = in.readUnsignedByte();
                check(state <= 2 && mode <= 4 && track <= motions);
                var box = new AABB(in.readShort()/256d, in.readShort()/256d, in.readShort()/256d,
                        in.readShort()/256d, in.readShort()/256d, in.readShort()/256d);
                int[] cells = new int[in.readUnsignedShort()];
                indices -= cells.length;
                check(indices >= 0);
                for (int j = 0; j < cells.length; j++) {
                    cells[j] = in.readUnsignedShort();
                    check(cells[j] < count);
                }
                Faces[] levels = new Faces[3];
                for (int j = 0; j < 3; j++) {
                    int n = in.readInt();
                    check(n >= 0 && n <= remaining);
                    remaining -= n;
                    var paint = new int[n * 3];
                    var data = new float[n * 15];
                    boolean clear = false;
                    for (int f = 0; f < n; f++) {
                        int c = 3*f, v = 15*f;
                        paint[c] = in.readInt();
                        paint[c+1] = in.readInt();
                        paint[c+2] = in.readUnsignedByte();
                        clear |= (paint[c] & 255) < 255 || (paint[c+1] & 255) < 255;
                        for (int a = 0; a < 3; a++) data[v++] = in.readByte()/127f;
                        for (int a = 0; a < 12; a++) data[v++] = in.readShort()/256f;
                    }
                    levels[j] = new Faces(paint, data, clear);
                }
                parts[i] = new Part(state, mode, phase, tracks[track], box, cells,
                        mounts == null ? null : mounts[i], levels);
            }
            check(in.read() < 0);
            return new UhvModel(positions, parts);
        }
    }
}

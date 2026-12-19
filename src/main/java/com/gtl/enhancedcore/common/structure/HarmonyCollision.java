package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.DataInputStream;
import java.io.IOException;

/** Shared sparse CTV1 layers. Only integer tick poses are needed for block collisions. */
final class HarmonyCollision {
    static final HarmonyCollision INSTANCE = load();
    private final Layer fixed = new Layer("", 3168, 175443);
    private final Layer[] rotors = {
            new Layer("_r01_epoch", 117, 9448), new Layer("_r02_tide", 140, 7208),
            new Layer("_r03_penumbra", 141, 7076), new Layer("_r04_recess", 162, 5900),
            new Layer("_r05_fuse_en", 8, 335), new Layer("_r05_fuse_es", 8, 335),
            new Layer("_r05_fuse_wn", 8, 335), new Layer("_r05_fuse_ws", 8, 335)
    };
    private final Rotor[][] phases = new Rotor[HarmonyMotion.PERIOD][rotors.length];

    private static HarmonyCollision load() {
        try {
            return new HarmonyCollision();
        } catch (IOException e) {
            GTLEnhancedcore.LOGGER.error("Could not load EH-2 collision", e);
            return null;
        }
    }

    private static DataInputStream open(String path) throws IOException {
        var src = HarmonyCollision.class.getResourceAsStream(path);
        if (src == null) throw new IOException("Missing " + path);
        return PackedShm.open(src);
    }

    private HarmonyCollision() throws IOException {
        // Dedicated servers only need the animation tail, never allocate vertex or GPU buffers.
        try (var in = ModelPoseStream.open("/assets/gtl_enhancedcore/" + HarmonyMotion.PATH)) {
            HarmonyMotion.header(in);
            for (int i = 0; i < HarmonyMotion.COUNT; i++) {
                int vertices = in.readInt(), indices = in.readInt();
                if (vertices <= 0 || indices <= 0) throw new IOException("Invalid EH-2 mesh");
                in.skipGeometry(vertices, indices);
            }
            var motion = new HarmonyMotion(in);
            for (int tick = 0; tick < phases.length; tick++) {
                for (int i = 0; i < rotors.length; i++) {
                    var pose = motion.pose(i, HarmonyMotion.frame(tick, 0), new Matrix4f());
                    // Both the exported CTV1 and the placement use S = diag(-1,1,-1).
                    var forward = new Matrix4f().scaling(-1, 1, -1).mul(pose).scale(-1, 1, -1);
                    var lo = new Vector3f();
                    var hi = new Vector3f();
                    forward.transformAab(rotors[i].min, rotors[i].max, lo, hi);
                    phases[tick][i] = new Rotor(rotors[i], forward.invert(), lo.sub(.25f,.25f,.25f), hi.add(.25f,.25f,.25f));
                }
            }
        }
    }

    int mask(int x, int y, int z, long time) {
        int mask = fixed.cell(x, y, z);
        for (var rotor : phases[Math.floorMod(time, phases.length)]) {
            if (mask == 255) break;
            if (x < rotor.lo.x || y < rotor.lo.y || z < rotor.lo.z
                    || x > rotor.hi.x || y > rotor.hi.y || z > rotor.hi.z) continue;
            var point = new Vector3f();
            for (int bit = 0; bit < 8; bit++) {
                if ((mask & (1 << bit)) != 0) continue;
                rotor.inverse.transformPosition(x + ((bit & 1) == 0 ? -.25f : .25f),
                        y + ((bit & 2) == 0 ? -.25f : .25f), z + ((bit & 4) == 0 ? -.25f : .25f), point);
                int a = Math.round(point.x), b = Math.round(point.y), c = Math.round(point.z);
                int half = (point.x >= a ? 1 : 0) | (point.y >= b ? 2 : 0) | (point.z >= c ? 4 : 0);
                if ((rotor.layer.cell(a, b, c) & (1 << half)) != 0) mask |= 1 << bit;
            }
        }
        return mask;
    }

    private record Rotor(Layer layer, Matrix4f inverse, Vector3f lo, Vector3f hi) {}

    private static final class Layer {
        private final Int2ObjectOpenHashMap<byte[]> pages = new Int2ObjectOpenHashMap<>();
        private final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        private final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);

        Layer(String suffix, int count, int cells) throws IOException {
            try (var in = open("/data/gtl_enhancedcore/collision/eye_of_harmony" + suffix + ".bin.gz")) {
                if (in.readInt() != 0x43545631 || in.readUnsignedShort() != count) throw new IOException("Bad CTV1 header " + suffix);
                for (int i = 0; i < count; i++) {
                    int x = in.readByte(), y = in.readByte(), z = in.readByte();
                    byte[] page = new byte[512];
                    in.readFully(page);
                    if (pages.put(key(x, y, z), page) != null) throw new IOException("Duplicate CTV1 page");
                    for (int n = 0; n < 512; n++) if (page[n] != 0) {
                        cells--;
                        var center = new Vector3f(x*8 + (n>>6), y*8 + ((n>>3)&7), z*8 + (n&7));
                        min.min(center);
                        max.max(center);
                    }
                }
                if (cells != 0 || in.read() != -1) throw new IOException("Invalid CTV1 inventory " + suffix);
                min.sub(.5f,.5f,.5f);
                max.add(.5f,.5f,.5f);
            }
        }

        int cell(int x, int y, int z) {
            byte[] page = pages.get(key(x>>3, y>>3, z>>3));
            return page == null ? 0 : page[((x&7)<<6) | ((y&7)<<3) | (z&7)] & 255;
        }

        private static int key(int x, int y, int z) { return (x&255)<<16 | (y&255)<<8 | (z&255); }
    }
}

package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Per-part collision for the original SHM1 machines. Shared local surfaces and authored
 * animation keys, one immutable pose snapshot per active controller. The normal fixed mask
 * remains authoritative for all stationary pieces. Never bake a rotor's swept volume.
 */
final class MovingShell {
    enum Model {
        WEATHER("weather_anchor", 21, 22, 23, 24),
        JOINT("universal_joint_factory", 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20),
        STRIPPER("star_core_stripper", 1, 2, 44),
        FUSION("stellar_confinement_fusion_reactor", 10, 11),
        DRAGON("dragon_field_proliferation_core", 9, 10, 11, 12, 13, 14, 15),
        TERMINAL("causality_terminal", 33, 34, 35),
        PRESS("infinity_singularity_compressor", 12, 38, 39, 40, 52, 53, 54, 55, 56, 57);

        final String name;
        final int[] meshes;
        private volatile List<Part> shared;

        Model(String name, int... meshes) {
            this.name = name;
            this.meshes = meshes;
        }

        List<Part> parts() {
            var cached = shared;
            return cached != null ? cached : load();
        }

        private synchronized List<Part> load() {
            if (shared != null) return shared;
            try (var in = ModelPoseStream.open("/assets/gtl_enhancedcore/models/formed/" + name + ".bin.gz")) {
                if (in.readInt() != 0x53484d31) throw new IOException("Expected SHM1");
                int count = in.readUnsignedShort();
                int fixed = in.readUnsignedShort();
                int nodes = in.readUnsignedShort();
                for (int i = 0; i < count; i++) in.skipGeometry(in.readInt(), in.readInt());
                var surfaces = new HashMap<Integer, ThroneSurface>();
                for (int index : meshes) {
                    if (index < fixed || index >= count) throw new IOException("Invalid moving mesh " + index);
                    surfaces.put(index, new ThroneSurface(name + "_moving_" + index));
                }
                var parts = new ArrayList<Part>();
                for (int i = 0; i < nodes; i++) {
                    int parent = in.readShort(), mesh = in.readShort();
                    int mode = in.readUnsignedByte(), tag = in.readUnsignedByte();
                    var surface = surfaces.get(mesh);
                    var position = track(in, 3, surface != null);
                    var rotation = track(in, 4, surface != null);
                    var scale = track(in, 3, surface != null);
                    if (surface == null) continue;
                    if (parent != -1 || mode != 0 || tag != 0 && !(this == PRESS && tag == 1))
                        throw new IOException("Unexpected mechanical node " + i);
                    parts.add(new Part(surface, position, rotation, scale, this == PRESS && tag == 0));
                }
                if (parts.isEmpty() || in.read() != -1) throw new IOException("Invalid mechanical inventory");
                return shared = List.copyOf(parts);
            } catch (IOException | RuntimeException problem) {
                GTLEnhancedcore.LOGGER.error("Using fixed collision only for {}", name, problem);
                return shared = List.of();
            }
        }

        private static float[] track(ModelPoseStream in, int width, boolean keep) throws IOException {
            int size = in.readUnsignedShort() * width;
            if (!keep) {
                in.skipNBytes(4L * size);
                return null;
            }
            if (size == 0) throw new IOException("Missing rigid track");
            float[] values = new float[size];
            for (int i = 0; i < size; i++) values[i] = in.readFloat();
            return values;
        }
    }

    private record Part(ThroneSurface surface, float[] translation, float[] rotation, float[] scale, boolean continuous) {
        private static Vector3f sample(float[] a, int key, float weight) {
            int i = Math.min(key * 3, a.length - 3);
            if (i == a.length - 3) return new Vector3f(a[i], a[i+1], a[i+2]);
            return new Vector3f(a[i] + weight * (a[i+3] - a[i]),
                    a[i+1] + weight * (a[i+4] - a[i+1]), a[i+2] + weight * (a[i+5] - a[i+2]));
        }

        private Quaternionf rotationAt(int offset) {
            return new Quaternionf(rotation[offset], rotation[offset + 1], rotation[offset + 2], rotation[offset + 3]);
        }

        ThroneSurface.Instance place(float frame) {
            int k = Math.max(0, (int) frame);
            float weight = Math.max(0f, frame - k);
            var s = sample(scale, k, weight);
            if (Math.min(s.x, Math.min(s.y, s.z)) < .001f) return null;
            var pos = sample(translation, k, weight);
            int i = Math.min(k * 4, rotation.length - 4);
            var q = rotationAt(i);
            if (i + 4 < rotation.length) q.slerp(rotationAt(i + 4), weight);
            // Mesh-local masks are stored in the original authoring axes. Convert to the
            // unrotated north-facing coordinates used by Placement.localCell exactly once.
            var transform = new Matrix4f().scaling(-1, 1, -1).translate(pos).rotate(q).scale(s);
            return surface.place(transform);
        }
    }

    private final Model model;
    private static final ThroneSurface.Instance[] EMPTY = new ThroneSurface.Instance[0];
    private volatile ThroneSurface.Instance[] poses = EMPTY;
    private float primary = Float.NaN, secondary = Float.NaN;

    MovingShell(Model model) { this.model = model; }

    void update(float frame) { update(frame, 0); }

    void update(float frame, float continuous) {
        if (frame == primary && continuous == secondary) return;
        var parts = model.parts();
        var next = new ThroneSurface.Instance[parts.size()];
        int size = 0;
        for (var part : parts) {
            var placed = part.place(part.continuous ? continuous : frame);
            if (placed != null) next[size++] = placed;
        }
        poses = size == next.length ? next : java.util.Arrays.copyOf(next, size);
        primary = frame;
        secondary = continuous;
    }

    int merge(int fixedMask, int x, int y, int z) {
        if (fixedMask != 255) for (var part : poses) fixedMask |= part.mask(x, y, z);
        return fixedMask;
    }

    boolean overlaps(long a, long b) {
        int x = BlockPos.getX(a), y = BlockPos.getY(a), z = BlockPos.getZ(a);
        int u = BlockPos.getX(b), v = BlockPos.getY(b), w = BlockPos.getZ(b);
        for (var part : poses) {
            if (part.overlaps(Math.min(x, u), Math.min(y, v), Math.min(z, w),
                    Math.max(x, u), Math.max(y, v), Math.max(z, w))) return true;
        }
        return false;
    }
}

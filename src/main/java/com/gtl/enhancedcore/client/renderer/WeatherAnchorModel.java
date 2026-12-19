package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import com.google.gson.JsonParser;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

import java.io.DataInputStream;
import java.io.IOException;

import static com.gtl.enhancedcore.GTLEnhancedcore.id;

/** WA-1 shares immutable GPU meshes across all anchors; only visible poses are sampled. */
final class WeatherAnchorModel {
    static final int PERIOD = 160;
    private static final int SAMPLES = 193, COUNT = 50, FIXED = 12, BATCH = 32;
    private static final String PATH = "models/formed/weather_anchor";
    private final ShmMesh[] meshes = new ShmMesh[COUNT];
    private final Node[] nodes = new Node[COUNT - FIXED];
    private final Matrix4f[] poses = new Matrix4f[COUNT];
    private final int[] counts = new int[COUNT];
    private final Matrix4f[][] batches = new Matrix4f[COUNT][BATCH];
    private final Matrix4f identity = new Matrix4f(), clip = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Vector3f t = new Vector3f(), s = new Vector3f(), lo = new Vector3f(), hi = new Vector3f();
    private final Quaternionf q = new Quaternionf(), next = new Quaternionf();

    private record Node(int mesh, int mode, int tag, float[] translations, float[] rotations, float[] scales, Matrix4f pose) {}

    WeatherAnchorModel(MachineUpload<?> assets) throws IOException {
        try (var reader = assets.getResourceOrThrow(id("formed_metadata/weather_anchor.timeline.json")).openAsReader()) {
            var meta = JsonParser.parseReader(reader).getAsJsonObject();
            if (!"WA-1".equals(meta.get("revision").getAsString()) || meta.get("samples").getAsInt() != SAMPLES
                    || meta.get("ticks").getAsInt() != PERIOD || meta.get("fps").getAsInt() != 24
                    || meta.get("frames").getAsInt() != SAMPLES - 1 || meta.get("mesh_count").getAsInt() != COUNT
                    || meta.get("fixed").getAsInt() != FIXED || meta.get("dynamic_records").getAsInt() != nodes.length) {
                throw new IOException("Unexpected WA-1 timeline");
            }
        }
        try (var in = PackedShm.open(assets.open(id(PATH + ".bin.gz")))) {
            if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != COUNT
                    || in.readUnsignedShort() != FIXED || in.readUnsignedShort() != nodes.length) {
                throw new IOException("Invalid WA-1 SHM1 header");
            }
            long indices = 0;
            for (int i = 0; i < COUNT; i++) {
                meshes[i] = ShmMesh.read(in, assets);
                indices += meshes[i].indexCount();
            }
            var assigned = new boolean[COUNT];
            for (int i = 0; i < nodes.length; i++) {
                int parent = in.readShort(), mesh = in.readShort(), mode = in.readUnsignedByte(), tag = in.readUnsignedByte();
                if (parent != -1 || mesh < FIXED || mesh >= COUNT || assigned[mesh]
                        || (mode & ~63) != 0 || tag > 7) throw new IOException("Invalid WA-1 node " + i);
                assigned[mesh] = true;
                nodes[i] = new Node(mesh, mode, tag, track(in, 3), track(in, 4), track(in, 3), new Matrix4f());
            }
            if (indices != 330052L * 3 || in.read() != -1) throw new IOException("Unexpected WA-1 geometry inventory");
        }
    }

    private static float[] track(DataInputStream in, int width) throws IOException {
        int keys = in.readUnsignedShort();
        if (keys != 1 && keys != SAMPLES) throw new IOException("Invalid WA-1 track length");
        var values = new float[keys * width];
        for (int i = 0; i < values.length; i++) {
            values[i] = in.readFloat();
            if (!Float.isFinite(values[i])) throw new IOException("Invalid WA-1 track sample");
        }
        return values;
    }

    int prepare(Matrix4f view, Matrix4f projection, int mask, float frame) {
        frustum.set(clip.set(projection).mul(view));
        int passes = 0;
        for (int i = 0; i < FIXED; i++) {
            poses[i] = frustum.testAab(meshes[i].min(), meshes[i].max()) ? identity : null;
            if (poses[i] != null) passes |= 1;
        }
        int key = (int) frame;
        float frac = frame - key;
        for (var node : nodes) {
            poses[node.mesh] = null;
            if (node.mode != 0 && (mask == 0 || (node.mode != 32 && (node.mode & mask) == 0))) continue;
            vector(node.scales, key, frac, s);
            float axis = Math.min(s.x, Math.min(s.y, s.z));
            if (axis <= 0 || axis * axis < .000003f) continue;
            vector(node.translations, key, frac, t);
            int offset = node.rotations.length == 4 ? 0 : key * 4;
            quaternion(node.rotations, offset, q);
            if (node.rotations.length != 4) q.slerp(quaternion(node.rotations, offset + 4, next), frac);
            var mesh = meshes[node.mesh];
            node.pose.translationRotateScale(t, q, s).transformAab(mesh.min(), mesh.max(), lo, hi);
            if (frustum.testAab(lo, hi)) {
                poses[node.mesh] = node.pose;
                passes |= 1 << node.tag;
            }
        }
        return passes;
    }

    void draw(int uniform, int pass) {
        if (pass == 0) for (int i = 0; i < FIXED; i++) if (poses[i] != null) batches[i][counts[i]++] = poses[i];
        for (var node : nodes) if (node.tag == pass && poses[node.mesh] != null) {
            batches[node.mesh][counts[node.mesh]++] = poses[node.mesh];
        }
        try (var stack = MemoryStack.stackPush()) {
            var values = stack.mallocFloat(BATCH * 16);
            for (int i = 0; i < COUNT; i++) {
                int count = counts[i];
                if (count == 0) continue;
                counts[i] = 0;
                var mesh = meshes[i];
                for (int n = 0; n < count; n++) batches[i][n].get(n * 16, values);
                values.limit(count * 16);
                GL20.glUniformMatrix4fv(uniform, false, values);
                mesh.draw(count);
                values.clear();
            }
        }
    }

    static void vector(float[] values, int key, float t, Vector3f out) {
        if (values.length == 3) out.set(values[0], values[1], values[2]);
        else {
            int i = key * 3;
            out.set(mix(values[i], values[i + 3], t), mix(values[i + 1], values[i + 4], t),
                    mix(values[i + 2], values[i + 5], t));
        }
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    static Quaternionf quaternion(float[] values, int i, Quaternionf out) {
        return out.set(values[i], values[i + 1], values[i + 2], values[i + 3]);
    }
}

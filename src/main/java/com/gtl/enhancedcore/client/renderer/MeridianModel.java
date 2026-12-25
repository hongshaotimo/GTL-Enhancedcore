package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import com.google.gson.JsonParser;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL20;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

import static com.gtl.enhancedcore.GTLEnhancedcore.id;

/** Meridian-2 SHM1. Geometry is shared across machines and each visible mesh is drawn in instance batches. */
final class MeridianModel {
    private static final String ROOT = "models/formed/space_infinity_integrated_ore_processor";
    private static final int MESH_COUNT = 73, FIXED_COUNT = 5, NODE_COUNT = 109, BATCH = 32;
    private final ShmMesh[] meshes = new ShmMesh[MESH_COUNT];
    private final Node[] nodes = new Node[NODE_COUNT];
    private final int[] counts = new int[MESH_COUNT];
    private final Matrix4f[][] parts = new Matrix4f[MESH_COUNT][BATCH];
    private final Matrix4f identity = new Matrix4f(), clip = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Vector3f translation = new Vector3f(), scale = new Vector3f(), min = new Vector3f(), max = new Vector3f();
    private final Quaternionf rotation = new Quaternionf(), nextRotation = new Quaternionf();
    private final int samples, period;
    private final float framesPerTick, cutoff;

    private record Node(int mesh, int mode, int tag, float[] translations, float[] rotations, float[] scales, Matrix4f transform) {
        boolean inPass(int pass) { return pass == 0 ? tag < 2 : tag == pass; }
    }

    MeridianModel(MachineUpload<?> resources) throws IOException {
        try (var reader = resources.getResourceOrThrow(id(ROOT + ".timeline.json")).openAsReader()) {
            var timeline = JsonParser.parseReader(reader).getAsJsonObject();
            var base = timeline.getAsJsonObject("base");
            samples = base.get("samples").getAsInt();
            period = base.get("period_ticks").getAsInt();
            framesPerTick = base.get("fps").getAsFloat() / timeline.get("ticks_per_second").getAsInt();
            cutoff = timeline.get("scale_cutoff").getAsFloat();
            if (!"Meridian-2".equals(timeline.get("schema").getAsString()) || samples != 385 || period != 320
                    || framesPerTick != 1.2f || cutoff != .0001f) throw new IOException("Invalid Meridian-2 timeline");
        }
        try (var resource = resources.open(id(ROOT + ".bin.gz"));
             var in = PackedShm.open(resource)) {
            if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != MESH_COUNT
                    || in.readUnsignedShort() != FIXED_COUNT || in.readUnsignedShort() != NODE_COUNT)
                throw new IOException("Invalid Meridian-2 SHM1 header");
            int uniqueIndices = 0, expandedIndices = 0;
            for (int i = 0; i < meshes.length; i++) {
                meshes[i] = ShmMesh.read(in, resources);
                uniqueIndices += meshes[i].indexCount();
                if (i < FIXED_COUNT) expandedIndices += meshes[i].indexCount();
            }
            int[] tags = new int[8], instanceCounts = new int[MESH_COUNT];
            for (int i = 0; i < nodes.length; i++) {
                int parent = in.readShort(), mesh = in.readShort(), mode = in.readUnsignedByte(), tag = in.readUnsignedByte();
                if (parent != -1 || mesh < 0 || mesh >= MESH_COUNT || mode > 1 || tag > 3)
                    throw new IOException("Invalid SHM1 node " + i);
                nodes[i] = new Node(mesh, mode, tag, track(in, 3), track(in, 4), track(in, 3), new Matrix4f());
                expandedIndices += meshes[mesh].indexCount();
                tags[mode * 4 + tag]++;
                if (++instanceCounts[mesh] > 14 || mesh < FIXED_COUNT) throw new IOException("Invalid Meridian mesh assignment");
            }
            if (uniqueIndices != 775604 * 3 || expandedIndices != 969408 * 3 || in.read() != -1
                    || !Arrays.equals(tags, new int[]{0, 36, 0, 0, 60, 0, 3, 10}))
                throw new IOException("Unexpected Meridian-2 geometry or draw groups");
        }
    }

    private float[] track(DataInputStream in, int width) throws IOException {
        int keys = in.readUnsignedShort();
        if (keys != 1 && keys != samples) throw new IOException("Invalid SHM1 track length " + keys);
        var values = new float[keys * width];
        for (int i = 0; i < values.length; i++) {
            values[i] = in.readFloat();
            if (!Float.isFinite(values[i])) throw new IOException("Nonfinite SHM1 track value");
        }
        return values;
    }

    float frame(long tick, float partial) {
        return (Math.floorMod(tick, period) + partial) * framesPerTick % (samples - 1);
    }

    void view(Matrix4f view, Matrix4f projection) { frustum.set(clip.set(projection).mul(view)); }

    void draw(int uniform, int pass, boolean active, float frame) {
        Arrays.fill(counts, 0);
        if (pass == 0) for (int i = 0; i < FIXED_COUNT; i++) {
            if (frustum.testAab(meshes[i].min(), meshes[i].max())) parts[i][counts[i]++] = identity;
        }
        for (var node : nodes) {
            if (!node.inPass(pass) || (!active && node.mode == 1)) continue;
            int key = (int) frame;
            float t = frame - key;
            vector(node.scales, key, t, scale);
            if (Math.min(scale.x, Math.min(scale.y, scale.z)) < cutoff) continue;
            var mesh = meshes[node.mesh];
            vector(node.translations, key, t, translation);
            int q = node.rotations.length == 4 ? 0 : key * 4;
            quaternion(node.rotations, q, rotation);
            if (node.rotations.length != 4) rotation.slerp(quaternion(node.rotations, q + 4, nextRotation), t);
            node.transform.translationRotateScale(translation, rotation, scale).transformAab(mesh.min(), mesh.max(), min, max);
            if (frustum.testAab(min, max)) parts[node.mesh][counts[node.mesh]++] = node.transform;
        }
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            var data = stack.mallocFloat(BATCH * 16);
            for (int mesh = 0; mesh < MESH_COUNT; mesh++) {
                int count = counts[mesh];
                if (count == 0) continue;
                var geometry = meshes[mesh];
                for (int offset = 0; offset < count; offset += BATCH) {
                    int size = Math.min(BATCH, count - offset);
                    for (int i = 0; i < size; i++) parts[mesh][offset + i].get(i * 16, data);
                    data.limit(size * 16);
                    GL20.glUniformMatrix4fv(uniform, false, data);
                    geometry.draw(size);
                    data.clear();
                }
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

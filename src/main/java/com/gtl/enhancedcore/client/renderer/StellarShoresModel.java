package com.gtl.enhancedcore.client.renderer;

import com.mojang.blaze3d.platform.GlStateManager;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.FloatBuffer;
import java.util.zip.GZIPInputStream;

/** Render-thread shared indexed geometry. Vertex/index streams are packed little endian. */
final class StellarShoresModel {
    static final StellarShoresModel INSTANCE = new StellarShoresModel();
    private static final int BATCH = 32;
    private final Mesh[] meshes;
    private final Node[] nodes;
    private final int staticCount;
    private final Matrix4f clip = new Matrix4f(), identity = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Vector3f translation = new Vector3f(), scale = new Vector3f();
    private final Quaternionf rotation = new Quaternionf(), next = new Quaternionf();
    private final float[] single = new float[16];
    private final FloatBuffer transforms = BufferUtils.createFloatBuffer(BATCH * 16);
    private final Vector3f min = new Vector3f(), max = new Vector3f();
    private final Node[][] instances = {new Node[64], new Node[6], new Node[6]};
    private int transformLocation;

    private record Node(int parent, int mesh, int mode, float[] position, float[] rotation, float[] scale, Matrix4f world) {}
    private static final class Mesh {
        final int vao = GlStateManager._glGenVertexArrays();
        final int count;
        final Vector3f min, max;

        Mesh(DataInputStream in) throws IOException {
            int vertices = in.readInt();
            count = in.readInt();
            min = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
            max = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
            GlStateManager._glBindVertexArray(vao);
            upload(in, GL15.GL_ARRAY_BUFFER, vertices * 28);
            upload(in, GL15.GL_ELEMENT_ARRAY_BUFFER, count * 4);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 28, 0L);
            GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, 28, 12L);
            GL20.glVertexAttribPointer(2, 4, GL11.GL_UNSIGNED_BYTE, true, 28, 20L);
            GL20.glVertexAttribPointer(3, 3, GL11.GL_BYTE, true, 28, 24L);
            for (int i = 0; i < 4; i++) GL20.glEnableVertexAttribArray(i);
        }

        private static void upload(DataInputStream in, int target, int size) throws IOException {
            var buf = MemoryUtil.memAlloc(size);
            try {
                buf.put(in.readNBytes(size)).flip();
                GlStateManager._glBindBuffer(target, GL15.glGenBuffers());
                GL15.glBufferData(target, buf, GL15.GL_STATIC_DRAW);
            } finally { MemoryUtil.memFree(buf); }
        }

        void draw(int copies) {
            GlStateManager._glBindVertexArray(vao);
            GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, count, GL11.GL_UNSIGNED_INT, 0L, copies);
        }
    }

    private StellarShoresModel() {
        try (var stream = getClass().getResourceAsStream("/assets/gtl_enhancedcore/models/formed/stellar_shores.bin.gz");
             var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
            if (in.readInt() != 0x53484d31) throw new IOException("Invalid Two Shores model");
            meshes = new Mesh[in.readUnsignedShort()];
            staticCount = in.readUnsignedShort();
            nodes = new Node[in.readUnsignedShort()];
            for (int i = 0; i < meshes.length; i++) meshes[i] = new Mesh(in);
            int[] counts = new int[3];
            for (int i = 0; i < nodes.length; i++) {
                int parent = in.readShort(), mesh = in.readShort(), mode = in.readUnsignedByte(), index = in.readUnsignedByte();
                var node = nodes[i] = new Node(parent, mesh, mode, track(in,3), track(in,4), track(in,3), new Matrix4f());
                if (mode == 3) instances[0][index-1] = node;
                if (mode == 5 || mode == 6) instances[mode-4][counts[mode-4]++] = node;
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static float[] track(DataInputStream in, int width) throws IOException {
        float[] samples = new float[in.readUnsignedShort()*width];
        for (int i=0; i<samples.length; i++) samples[i] = in.readFloat();
        return samples;
    }

    private static void sample(float[] v, int key, float t, Vector3f out) {
        if (v.length == 3) { out.set(v); return; }
        int i = key * 3;
        out.set(v[i] + (v[i+3]-v[i])*t, v[i+1] + (v[i+4]-v[i+1])*t, v[i+2] + (v[i+5]-v[i+2])*t);
    }

    private void transform(Node node, int key, float t) {
        sample(node.position, key, t, translation);
        sample(node.scale, key, t, scale);
        var q = node.rotation;
        int i = q.length == 4 ? 0 : key * 4;
        rotation.set(q[i], q[i+1], q[i+2], q[i+3]);
        if (q.length > 4) rotation.slerp(next.set(q[i+4], q[i+5], q[i+6], q[i+7]), t);
        node.world.set(node.parent < 0 ? identity : nodes[node.parent].world).translate(translation).rotate(rotation).scale(scale);
    }

    void draw(Matrix4f view, Matrix4f projection, int location, float ticks, int quality, int arrays) {
        transformLocation = location;
        frustum.set(clip.set(projection).mul(view));
        identity.get(single);
        GL20.glUniformMatrix4fv(location, false, single);
        for (int i=0; i<staticCount; i++) {
            var mesh = meshes[i];
            if (frustum.testAab(mesh.min, mesh.max)) mesh.draw(1);
        }
        float frame = ticks * 1.2F;
        int key = Math.min(575, (int) frame);
        float t = frame - key;
        for (var node : nodes) {
            if (node.mode == 3 || node.mode >= 5 || !StellarVortexMotion.visible(node.mode,quality,arrays)) continue;
            transform(node,key,t);
            // Transform parents even when their own mesh is outside the view.
            if (node.mesh < 0 || !visible(node)) continue;
            node.world.get(single);
            GL20.glUniformMatrix4fv(location, false, single);
            meshes[node.mesh].draw(1);
        }
        if (quality == 0) return;
        drawCopies(instances[0], arrays, key, t);
        drawCopies(instances[1], 6, key, t);
        drawCopies(instances[2], 6, key, t);
    }

    private boolean visible(Node node) {
        var mesh = meshes[node.mesh];
        node.world.transformAab(mesh.min, mesh.max, min, max);
        return frustum.testAab(min, max);
    }

    private void drawCopies(Node[] group, int count, int key, float t) {
        // Select the unlocked prefix before culling, so B64 cannot replace an off-screen B01.
        transforms.clear();
        for (int i=0; i<count; i++) {
            Node node = group[i];
            transform(node,key,t);
            if (!visible(node)) continue;
            node.world.get(transforms);
            transforms.position(transforms.position() + 16);
            if (!transforms.hasRemaining()) flush(meshes[node.mesh]);
        }
        if (transforms.position() > 0) flush(meshes[group[0].mesh]);
    }

    private void flush(Mesh mesh) {
        int count = transforms.position() / 16;
        GL20.glUniformMatrix4fv(transformLocation, false, transforms.flip());
        mesh.draw(count);
        transforms.clear();
    }
}

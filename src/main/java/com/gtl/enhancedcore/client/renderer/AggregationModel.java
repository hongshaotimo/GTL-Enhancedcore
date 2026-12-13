package com.gtl.enhancedcore.client.renderer;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.FloatBuffer;
import java.util.zip.GZIPInputStream;

/** Render-thread-only, shared between all controllers. CAL1 is packed by tools/import_create_aggregation.py. */
final class AggregationModel {
    static final AggregationModel INSTANCE = new AggregationModel();
    private static final int BATCH = 32;
    private final Mesh[] meshes;
    private final Node[] nodes;
    private final Matrix4f clip = new Matrix4f(), localClip = new Matrix4f(), part = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private float sampledTicks = Float.NaN;
    private int transforms, normals;
    private final Vector3f translation = new Vector3f(), scale = new Vector3f();
    private final Quaternionf rotation = new Quaternionf(), next = new Quaternionf();

    private record Node(int parent, int mesh, int fx, float[] position, float[] rotation, float[] scale,
                        boolean moving, Matrix4f world, Matrix3f normal, Vector3f min, Vector3f max) {}

    /** Each mesh collects visible instances across all looms, with bounded scratch storage. */
    private static final class Mesh {
        final VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY);
        final FloatBuffer parts = BufferUtils.createFloatBuffer(BATCH * 16);
        final FloatBuffer normals = BufferUtils.createFloatBuffer(BATCH * 9);
        final int vertices;

        Mesh(int vertices) { this.vertices = vertices; }

        void flush(int transformLocation, int normalLocation) {
            int count = parts.position() / 16;
            if (count == 0) return;
            GL20.glUniformMatrix4fv(transformLocation, false, parts.flip());
            GL20.glUniformMatrix3fv(normalLocation, false, normals.flip());
            buffer.bind();
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, vertices, count);
            parts.clear();
            normals.clear();
        }
    }

    private AggregationModel() {
        String path = "/assets/gtl_enhancedcore/models/formed/create_aggregation.cal.gz";
        try (var stream = AggregationModel.class.getResourceAsStream(path);
             var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
            if (in.readInt() != 0x43414c31) throw new IOException("Invalid CAL1 model");
            meshes = new Mesh[in.readUnsignedShort()];
            nodes = new Node[in.readUnsignedShort()];
            var buffer = new BufferBuilder(128 * 1024);
            for (int i = 0; i < meshes.length; i++) {
                buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
                var mesh = meshes[i] = new Mesh(in.readInt());
                for (int n = mesh.vertices; n > 0; n--) {
                    float x = in.readFloat(), y = in.readFloat(), z = in.readFloat();
                    translation.set(x, y, z);
                    mesh.min.min(translation);
                    mesh.max.max(translation);
                    float u = in.readFloat(), v = in.readFloat();
                    float nx = in.readByte()/127F, ny = in.readByte()/127F, nz = in.readByte()/127F;
                    buffer.vertex(x, y, z).uv(u, v)
                            .color(in.readUnsignedByte(), in.readUnsignedByte(), in.readUnsignedByte(), in.readUnsignedByte())
                            .normal(nx, ny, nz).endVertex();
                }
                mesh.buffer.bind();
                mesh.buffer.upload(buffer.end());
            }
            VertexBuffer.unbind();
            for (int i = 0; i < nodes.length; i++) {
                int parent = in.readShort(), mesh = in.readShort(), fx = in.readUnsignedByte();
                float[] p = track(in, 3), q = track(in, 4), s = track(in, 3);
                boolean moving = p.length > 3 || q.length > 4 || s.length > 3 || parent >= 0 && nodes[parent].moving;
                nodes[i] = new Node(parent, mesh, fx, p, q, s, moving, new Matrix4f(), new Matrix3f(), new Vector3f(), new Vector3f());
                if (!moving) transform(nodes[i], 0, 0);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static float[] track(DataInputStream in, int width) throws IOException {
        var values = new float[width * in.readUnsignedShort()];
        for (int i = 0; i < values.length; i++) values[i] = in.readFloat();
        return values;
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
        // Parents precede children. Reflect glTF +Z once, not once per node.
        if (node.parent < 0) node.world.scaling(1, 1, -1);
        else node.world.set(nodes[node.parent].world);
        node.world.translate(translation).rotate(rotation).scale(scale);
        if (node.mesh < 0) return;
        if (Math.abs(node.world.determinant3x3()) < 1e-10F) {
            node.min.x = Float.NaN; // Keyframed zero scale: no geometry or invertible normal matrix.
            return;
        }
        node.world.normal(node.normal);
        var mesh = meshes[node.mesh];
        node.world.transformAab(mesh.min, mesh.max, node.min, node.max);
    }

    void begin(Matrix4f view, Matrix4f projection, int transforms, int normals) {
        this.transforms = transforms;
        this.normals = normals;
        clip.set(projection).mul(view);
    }

    void submit(Vec3 origin, Vec3 eye, float ticks, int quality) {
        float x = (float)(origin.x-eye.x), y = (float)(origin.y-eye.y), z = (float)(origin.z-eye.z);
        double distanceSq = origin.distanceToSqr(eye);
        frustum.set(localClip.set(clip).translate(x, y, z));
        // Active looms share a clock. Stopped ones retain their own last pose.
        if (ticks != sampledTicks) {
            float frame = (ticks % 480) * 1.2F;
            int key = Math.min(575, (int) frame);
            for (var node : nodes) if (node.moving) transform(node, key, frame-key);
            sampledTicks = ticks;
        }
        for (var node : nodes) {
            if (node.mesh < 0 || Float.isNaN(node.min.x)) continue;
            if (node.fx != 0 && (quality == 0 || (node.fx == 17 && (quality == 1 || distanceSq > 224*224))
                    || (node.fx >= 10 && node.fx <= 12 && distanceSq < 9*9))) continue;
            if (!frustum.testAab(node.min, node.max)) continue;
            var mesh = meshes[node.mesh];
            part.set(node.world).translateLocal(x, y, z).get(mesh.parts);
            node.normal.get(mesh.normals);
            // JOML writes at the current absolute offset without advancing the buffer.
            mesh.parts.position(mesh.parts.position() + 16);
            mesh.normals.position(mesh.normals.position() + 9);
            if (!mesh.parts.hasRemaining()) mesh.flush(transforms, normals);
        }
    }

    void flush() {
        for (var mesh : meshes) mesh.flush(transforms, normals);
        VertexBuffer.unbind();
    }
}

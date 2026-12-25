package com.gtl.enhancedcore.client.renderer;

import com.mojang.blaze3d.platform.GlStateManager;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;
import org.lwjgl.system.MemoryUtil;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/** One worker-owned, then render-owned mesh. SHM1 and converted CAL1 share the same 28-byte layout. */
final class ShmMesh implements AutoCloseable {
    private final int vertexBytes, indexCount;
    private final MachineResidency.DrawClock clock;
    private final Vector3f min, max;
    private ByteBuffer data;
    private int vao, vertices, elements;
    private MeshRanges ranges;
    private MeshCoverage coverage;

    private ShmMesh(int count, int indices, Vector3f min, Vector3f max, MachineUpload batch) throws IOException {
        if (count <= 0 || count > 2_000_000 || indices < 0 || indices > 6_000_000 || indices % 3 != 0)
            throw new IOException("Invalid formed mesh dimensions");
        clock = batch.clock;
        vertexBytes = count * 28;
        indexCount = indices;
        this.min = min;
        this.max = max;
        int bytes = vertexBytes + indices * 4;
        batch.reserve(this, bytes); // also owns partially decoded meshes on failure or cancellation
        data = MemoryUtil.memAlloc(bytes);
    }

    static ShmMesh read(DataInputStream in, MachineUpload batch) throws IOException {
        int vertices = in.readInt(), indices = in.readInt();
        var min = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
        var max = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
        if (indices <= 0 || !min.isFinite() || !max.isFinite()) throw new IOException("Invalid SHM1 mesh");
        var mesh = new ShmMesh(vertices, indices, min, max, batch);
        var data = mesh.data;
        var scratch = batch.scratch();
        while (data.hasRemaining()) {
            batch.check();
            int length = Math.min(data.remaining(), scratch.length);
            in.readFully(scratch, 0, length);
            data.put(scratch, 0, length);
        }
        data.flip();
        return mesh;
    }

    ShmMesh rigid() {
        ranges = MeshRanges.build(data, vertexBytes, indexCount);
        return this;
    }

    static void defineLayout() {
        GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 28, 0L);
        GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, 28, 12L);
        GL20.glVertexAttribPointer(2, 4, GL11.GL_UNSIGNED_BYTE, true, 28, 20L);
        // Normal.w carries signed edge wear / contact shade. Existing vec3 shaders ignore it.
        GL20.glVertexAttribPointer(3, 4, GL11.GL_BYTE, true, 28, 24L);
        for (int i = 0; i < 4; i++) GL20.glEnableVertexAttribArray(i);
    }

    static ShmMesh readTriangles(DataInputStream in, MachineUpload batch) throws IOException {
        int count = in.readInt();
        if (count % 3 != 0) throw new IOException("Incomplete CAL1 triangle");
        var mesh = new ShmMesh(count, 0, new Vector3f(Float.POSITIVE_INFINITY),
                new Vector3f(Float.NEGATIVE_INFINITY), batch);
        var data = mesh.data;
        var point = new Vector3f();
        for (int i = 0; i < count; i++) {
            if ((i & 4095) == 0) batch.check();
            point.set(in.readFloat(), in.readFloat(), in.readFloat());
            if (!point.isFinite()) throw new IOException("Invalid CAL1 position");
            mesh.min.min(point);
            mesh.max.max(point);
            data.putFloat(point.x).putFloat(point.y).putFloat(point.z).putFloat(in.readFloat()).putFloat(in.readFloat());
            // Equivalent to BufferVertexConsumer.normal(byte / 127F), including the -128 clamp.
            byte x = normal(in.readByte()), y = normal(in.readByte()), z = normal(in.readByte());
            data.put(in.readByte()).put(in.readByte()).put(in.readByte()).put(in.readByte());
            data.put(x).put(y).put(z).put((byte) 0);
        }
        data.flip();
        return mesh;
    }

    private static byte normal(byte n) { return (byte) (Math.max(-1f, n / 127f) * 127f); }

    int vao() { return vao; }
    int indexCount() { return indexCount; }
    Vector3f min() { return min; }
    Vector3f max() { return max; }
    boolean uploaded() { return data == null; }

    /** Never submit a whole multi-megabyte mesh as one glBufferData call. */
    int upload(int limit) {
        if (vao == 0) {
            vao = GlStateManager._glGenVertexArrays();
            vertices = GlStateManager._glGenBuffers();
            if (indexCount > 0) elements = GlStateManager._glGenBuffers();
        }
        GlStateManager._glBindVertexArray(vao);
        boolean vertex = data.position() < vertexBytes;
        int target = vertex ? GL15.GL_ARRAY_BUFFER : GL15.GL_ELEMENT_ARRAY_BUFFER;
        int length = vertex ? vertexBytes : indexCount * 4;
        int offset = vertex ? data.position() : data.position() - vertexBytes;
        int bytes = Math.min(limit, length - offset);
        GlStateManager._glBindBuffer(target, vertex ? vertices : elements);
        var slice = data.slice(data.position(), bytes);
        if (bytes == length) GL15.glBufferData(target, slice, GL15.GL_STATIC_DRAW);
        else {
            if (offset == 0) GL15.glBufferData(target, length, GL15.GL_STATIC_DRAW);
            GL15.glBufferSubData(target, offset, slice);
        }
        data.position(data.position() + bytes);
        if (vertex && data.position() == vertexBytes) {
            defineLayout();
        }
        if (!data.hasRemaining()) freeData();
        return bytes;
    }

    /** Fixed parts only. Preserve the unmodified stream for previews, packs and unsupported targets. */
    boolean drawFixed(FrustumIntersection frustum, Matrix4f view, Matrix4f projection) {
        // Only the range builder has checked the complete input for sane indices and
        // finite positions. Rejected or dynamic geometry must use the ordinary VAO.
        if (ranges != null && MeshCoverage.accepts(indexCount)) {
            if (coverage == null) coverage = new MeshCoverage();
            if (coverage.draw(vertices, elements, indexCount, view, projection)) {
                clock.submitted();
                return true;
            }
        }
        GlStateManager._glBindVertexArray(vao);
        if (ranges != null && MeshCoverage.rangesAllowed()
                && frustum.intersectAab(min, max) != FrustumIntersection.INSIDE) {
            if (!ranges.draw(frustum, MeshCoverage.planes().active(min, max))) return false;
        } else GL11.glDrawElements(GL11.GL_TRIANGLES, indexCount, GL11.GL_UNSIGNED_INT, 0L);
        clock.submitted();
        return true;
    }

    void draw() {
        GlStateManager._glBindVertexArray(vao);
        GL11.glDrawElements(GL11.GL_TRIANGLES, indexCount, GL11.GL_UNSIGNED_INT, 0L);
        clock.submitted();
    }

    void draw(int instances) {
        GlStateManager._glBindVertexArray(vao);
        if (indexCount == 0) GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, vertexBytes / 28, instances);
        else GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, indexCount, GL11.GL_UNSIGNED_INT, 0L, instances);
        clock.submitted();
    }

    private void freeData() {
        if (data != null) MemoryUtil.memFree(data);
        data = null;
    }

    @Override public void close() {
        freeData();
        if (coverage != null) coverage.close();
        if (vao != 0) GlStateManager._glDeleteVertexArrays(vao);
        if (vertices != 0) GlStateManager._glDeleteBuffers(vertices);
        if (elements != 0) GlStateManager._glDeleteBuffers(elements);
        vao = vertices = elements = 0;
    }
}

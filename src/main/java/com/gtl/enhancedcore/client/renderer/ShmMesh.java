// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.client.renderer.MachineResidency.DrawClock;
import com.mojang.blaze3d.platform.GlStateManager;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;
import org.lwjgl.system.MemoryUtil;

final class ShmMesh implements AutoCloseable {
    private final int vertexBytes;
    private final int indexCount;
    private final int stride;
    private final DrawClock clock;
    private final Vector3f min;
    private final Vector3f max;
    private ByteBuffer data;
    private int vao;
    private int vertices;
    private int elements;
    private MeshRanges ranges;
    private MeshCoverage coverage;
    private boolean syphonLayout;
    private boolean neutronLayout;
    private boolean aepLayout;

    private ShmMesh(int count, int indices, Vector3f min, Vector3f max, MachineUpload batch) throws IOException {
        this(count, indices, min, max, batch, 28);
    }

    private ShmMesh(int count, int indices, Vector3f min, Vector3f max, MachineUpload batch, int stride) throws IOException {
        this.stride = stride;
        if (count > 0 && count <= 2000000 && indices >= 0 && indices <= 6000000 && indices % 3 == 0) {
            this.clock = batch.clock;
            this.vertexBytes = count * stride;
            this.indexCount = indices;
            this.min = min;
            this.max = max;
            int bytes = this.vertexBytes + indices * 4;
            batch.reserve(this, bytes);
            this.data = MemoryUtil.memAlloc(bytes);
        } else {
            throw new IOException("Invalid formed mesh dimensions");
        }
    }

    static ShmMesh read(DataInputStream in, MachineUpload batch) throws IOException {
        int vertices = in.readInt();
        int indices = in.readInt();
        Vector3f min = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
        Vector3f max = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
        if (indices > 0 && min.isFinite() && max.isFinite()) {
            ShmMesh mesh = new ShmMesh(vertices, indices, min, max, batch);
            ByteBuffer data = mesh.data;
            byte[] scratch = batch.scratch();

            while (data.hasRemaining()) {
                batch.check();
                int length = Math.min(data.remaining(), scratch.length);
                in.readFully(scratch, 0, length);
                data.put(scratch, 0, length);
            }

            data.flip();
            return mesh;
        } else {
            throw new IOException("Invalid SHM1 mesh");
        }
    }

    static ShmMesh rift(int count, int indices, MachineUpload batch) throws IOException {
        return new ShmMesh(count, indices, new Vector3f(-22.0F), new Vector3f(66.0F), batch, 80);
    }

    static ShmMesh syphon(int count, int indices, MachineUpload batch, int channels) throws IOException {
        if (channels != 3 && channels != 11) {
            throw new IOException("Invalid QS-1 morph channels");
        } else {
            return new ShmMesh(count, indices, new Vector3f(-61.0F), new Vector3f(107.0F), batch, channels == 3 ? 80 : 152);
        }
    }

    void syphonRange(int first, int count) {
        if (this.stride == 152 && !this.syphonLayout) {
            GlStateManager._glBindVertexArray(this.vao);
            int previous = GL11.glGetInteger(34964);
            GlStateManager._glBindBuffer(34962, this.vertices);

            for (int i = 5; i < 11; i++) {
                GL20.glVertexAttribPointer(4 + i, 3, 5126, false, this.stride, 20L + 12L * i);
                GL20.glEnableVertexAttribArray(4 + i);
            }

            GlStateManager._glBindBuffer(34962, previous);
            this.syphonLayout = true;
        }

        this.riftRange(first, count);
    }

    static ShmMesh neutron(int count, int indices, MachineUpload batch, int channels) throws IOException {
        if (channels != 5 && channels != 8 && channels != 14) {
            throw new IOException("Invalid ANA-2 morph channels");
        } else {
            return new ShmMesh(count, indices, new Vector3f(-56.0F, -1.0F, -33.0F), new Vector3f(56.0F, 202.0F, 37.0F), batch, 20 + 12 * channels);
        }
    }

    void neutronRange(int first, int count) {
        if (!this.neutronLayout) {
            GlStateManager._glBindVertexArray(this.vao);
            int old = GL11.glGetInteger(34964);
            GlStateManager._glBindBuffer(34962, this.vertices);
            int channels = (this.stride - 20) / 12;

            for (int i = 0; i < channels; i++) {
                GL20.glVertexAttribPointer(2 + i, 3, 5126, false, this.stride, 20L + 12L * i);
                GL20.glEnableVertexAttribArray(2 + i);
            }

            for (int i = channels + 2; i <= 8; i++) {
                GL20.glDisableVertexAttribArray(i);
            }

            GlStateManager._glBindBuffer(34962, old);
            this.neutronLayout = true;
        }

        this.riftRange(first, count);
    }

    static ShmMesh aep(int count, int indices, MachineUpload batch) throws IOException {
        return new ShmMesh(count, indices, new Vector3f(-35.0F, 30.0F, -10.0F), new Vector3f(35.0F, 46.0F, 10.0F), batch, 104);
    }

    void aepRange(int first, int count) {
        if (!this.aepLayout) {
            GlStateManager._glBindVertexArray(this.vao);
            int old = GL11.glGetInteger(34964);
            GlStateManager._glBindBuffer(34962, this.vertices);

            for (int i = 5; i < 7; i++) {
                GL20.glVertexAttribPointer(4 + i, 3, 5126, false, this.stride, 20L + 12L * i);
                GL20.glEnableVertexAttribArray(4 + i);
            }

            GlStateManager._glBindBuffer(34962, old);
            this.aepLayout = true;
        }

        this.riftRange(first, count);
    }

    ByteBuffer riftBytes() {
        return this.data;
    }

    ShmMesh rigid() {
        this.ranges = MeshRanges.build(this.data, this.vertexBytes, this.indexCount);
        return this;
    }

    static void defineLayout() {
        GL20.glVertexAttribPointer(0, 3, 5126, false, 28, 0L);
        GL20.glVertexAttribPointer(1, 2, 5126, false, 28, 12L);
        GL20.glVertexAttribPointer(2, 4, 5121, true, 28, 20L);
        GL20.glVertexAttribPointer(3, 4, 5120, true, 28, 24L);

        for (int i = 0; i < 4; i++) {
            GL20.glEnableVertexAttribArray(i);
        }
    }

    static ShmMesh readTriangles(DataInputStream in, MachineUpload batch) throws IOException {
        int count = in.readInt();
        if (count % 3 != 0) {
            throw new IOException("Incomplete CAL1 triangle");
        } else {
            ShmMesh mesh = new ShmMesh(count, 0, new Vector3f(Float.POSITIVE_INFINITY), new Vector3f(Float.NEGATIVE_INFINITY), batch);
            ByteBuffer data = mesh.data;
            Vector3f point = new Vector3f();

            for (int i = 0; i < count; i++) {
                if ((i & 4095) == 0) {
                    batch.check();
                }

                point.set(in.readFloat(), in.readFloat(), in.readFloat());
                if (!point.isFinite()) {
                    throw new IOException("Invalid CAL1 position");
                }

                mesh.min.min(point);
                mesh.max.max(point);
                data.putFloat(point.x).putFloat(point.y).putFloat(point.z).putFloat(in.readFloat()).putFloat(in.readFloat());
                byte x = normal(in.readByte());
                byte y = normal(in.readByte());
                byte z = normal(in.readByte());
                data.put(in.readByte()).put(in.readByte()).put(in.readByte()).put(in.readByte());
                data.put(x).put(y).put(z).put((byte)0);
            }

            data.flip();
            return mesh;
        }
    }

    private static byte normal(byte n) {
        return (byte)(Math.max(-1.0F, n / 127.0F) * 127.0F);
    }

    int vao() {
        return this.vao;
    }

    int indexCount() {
        return this.indexCount;
    }

    Vector3f min() {
        return this.min;
    }

    Vector3f max() {
        return this.max;
    }

    boolean uploaded() {
        return this.data == null;
    }

    int upload(int limit) {
        if (this.vao == 0) {
            this.vao = GlStateManager._glGenVertexArrays();
            this.vertices = GlStateManager._glGenBuffers();
            if (this.indexCount > 0) {
                this.elements = GlStateManager._glGenBuffers();
            }
        }

        GlStateManager._glBindVertexArray(this.vao);
        boolean vertex = this.data.position() < this.vertexBytes;
        int target = vertex ? '袒' : '袓';
        int length = vertex ? this.vertexBytes : this.indexCount * 4;
        int offset = vertex ? this.data.position() : this.data.position() - this.vertexBytes;
        int bytes = Math.min(limit, length - offset);
        GlStateManager._glBindBuffer(target, vertex ? this.vertices : this.elements);
        ByteBuffer slice = this.data.slice(this.data.position(), bytes);
        if (bytes == length) {
            GL15.glBufferData(target, slice, 35044);
        } else {
            if (offset == 0) {
                GL15.glBufferData(target, length, 35044);
            }

            GL15.glBufferSubData(target, offset, slice);
        }

        this.data.position(this.data.position() + bytes);
        if (vertex && this.data.position() == this.vertexBytes) {
            if (this.stride == 28) {
                defineLayout();
            } else {
                GL20.glVertexAttribPointer(0, 3, 5126, false, this.stride, 0L);
                GL20.glVertexAttribPointer(1, 2, 5126, false, this.stride, 12L);
                GL20.glEnableVertexAttribArray(0);
                GL20.glEnableVertexAttribArray(1);

                for (int j = 0; j < 5; j++) {
                    GL20.glVertexAttribPointer(4 + j, 3, 5126, false, this.stride, 20L + 12L * j);
                    GL20.glEnableVertexAttribArray(4 + j);
                }
            }
        }

        if (!this.data.hasRemaining()) {
            this.freeData();
        }

        return bytes;
    }

    boolean drawFixed(FrustumIntersection frustum, Matrix4f view, Matrix4f projection) {
        if (this.ranges != null && MeshCoverage.accepts(this.indexCount)) {
            if (this.coverage == null) {
                this.coverage = new MeshCoverage();
            }

            if (this.coverage.draw(this.vertices, this.elements, this.indexCount, view, projection)) {
                this.clock.submitted();
                return true;
            }
        }

        GlStateManager._glBindVertexArray(this.vao);
        if (this.ranges != null && MeshCoverage.rangesAllowed() && frustum.intersectAab(this.min, this.max) != -2) {
            if (!this.ranges.draw(frustum, MeshCoverage.planes().active(this.min, this.max))) {
                return false;
            }
        } else {
            GL11.glDrawElements(4, this.indexCount, 5125, 0L);
        }

        this.clock.submitted();
        return true;
    }

    void riftRange(int first, int count) {
        GlStateManager._glBindVertexArray(this.vao);
        GL11.glDrawElements(4, count, 5125, 4L * first);
        this.clock.submitted();
    }

    void draw() {
        GlStateManager._glBindVertexArray(this.vao);
        GL11.glDrawElements(4, this.indexCount, 5125, 0L);
        this.clock.submitted();
    }

    void draw(int instances) {
        GlStateManager._glBindVertexArray(this.vao);
        if (this.indexCount == 0) {
            GL31.glDrawArraysInstanced(4, 0, this.vertexBytes / 28, instances);
        } else {
            GL31.glDrawElementsInstanced(4, this.indexCount, 5125, 0L, instances);
        }

        this.clock.submitted();
    }

    private void freeData() {
        if (this.data != null) {
            MemoryUtil.memFree(this.data);
        }

        this.data = null;
    }

    @Override
    public void close() {
        this.freeData();
        if (this.coverage != null) {
            this.coverage.close();
        }

        if (this.vao != 0) {
            GlStateManager._glDeleteVertexArrays(this.vao);
        }

        if (this.vertices != 0) {
            GlStateManager._glDeleteBuffers(this.vertices);
        }

        if (this.elements != 0) {
            GlStateManager._glDeleteBuffers(this.elements);
        }

        this.vao = this.vertices = this.elements = 0;
    }
}

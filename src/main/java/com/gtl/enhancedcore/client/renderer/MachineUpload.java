package com.gtl.enhancedcore.client.renderer;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Exclusive ownership moves from the decoder to the render thread. A ticket is never
 * partially published: cancellation either leaves it to the decoder or closes it here. */
final class MachineUpload<T> implements ResourceProvider, Runnable, AutoCloseable {
    static final int SLICE = 1 << 20, FRAME_BYTES = 8 << 20;
    private static final long FRAME_NANOS = 1_500_000L;
    private final ResourceProvider source;
    final MachineResidency.Asset<T> owner;
    final int slot; // -1: validated tracks and geometry; otherwise exactly one image
    final int[] textures;
    final MachineResidency.DrawClock clock;
    private List<ShmMesh> meshes = new ArrayList<>();
    private byte[] scratch;
    private T model;
    private final MachineTexture.Fingerprint previous;
    private MachineTexture image;
    private long bytes;
    private int cursor;
    private volatile boolean cancelled, prepared;
    Throwable failure;

    MachineUpload(ResourceProvider source, MachineResidency.Asset<T> owner, int slot, int[] textures,
                  MachineResidency.DrawClock clock) {
        this.source = source;
        this.owner = owner;
        this.slot = slot;
        this.previous = slot < 0 ? null : owner.previous(slot);
        this.clock = clock;
        this.textures = textures;
    }

    @Override public Optional<Resource> getResource(ResourceLocation path) { return source.getResource(path); }

    void check() throws IOException {
        if (cancelled) throw new InterruptedIOException("Discarding obsolete model upload");
    }

    void reserve(ShmMesh mesh, int length) throws IOException {
        check();
        bytes += length;
        if (bytes > (128L << 20)) throw new IOException("Model geometry exceeds staging limit");
        meshes.add(mesh);
    }

    byte[] scratch() {
        if (scratch == null) scratch = new byte[65536];
        return scratch;
    }

    @Override public void run() {
        try {
            check();
            if (slot < 0) model = owner.loader.read(this);
            else {
                image = new MachineTexture(source, owner.maps[slot], previous);
                bytes = image.bytes();
            }
        } catch (IOException | RuntimeException | LinkageError error) {
            failure = error;
        } finally {
            scratch = null;
            synchronized (this) {
                if (!cancelled) prepared = true;
            }
            if (!prepared) close(); // cancelled before handoff: no GL handles exist
        }
    }

    boolean prepared() { return prepared; }

    void cancel() {
        synchronized (this) {
            cancelled = true;
            if (!prepared) return;
        }
        close();
    }

    boolean upload() {
        long deadline = System.nanoTime() + FRAME_NANOS;
        if (image != null) return image.upload(deadline);
        int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int buffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        try {
            int left = FRAME_BYTES;
            while (cursor < meshes.size()) {
                var mesh = meshes.get(cursor);
                left -= mesh.upload(SLICE);
                if (mesh.uploaded()) cursor++;
                if (left < SLICE || System.nanoTime() >= deadline) break;
            }
            return cursor == meshes.size();
        } finally {
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        }
    }

    void commit() {
        if (image != null) owner.bind(slot, image);
        owner.accept(slot, model, meshes, bytes);
        meshes = List.of();
    }

    static void release(List<ShmMesh> meshes) {
        if (meshes.isEmpty()) return;
        // GlStateManager._glDeleteBuffers temporarily rebinds GL_ARRAY_BUFFER on Linux.
        int buffer = meshes.getFirst().vao() == 0 ? -1 : GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        try {
            for (var mesh : meshes) mesh.close();
        } finally {
            if (buffer >= 0) GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        }
    }

    @Override public void close() {
        release(meshes);
        if (image != null) image.close();
    }
}

package com.gtl.enhancedcore.client.renderer;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.glavo.webp.WebPImageReader;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Consumer;

/** Private, generation-owned textures. Do not mutate or delete a TextureManager resource
 * which may also be in use by an item renderer, a preview, or another mod. */
final class MachineTexture implements AutoCloseable {
    record Spec(ResourceLocation file, int width, int height, int format, int mipLevels, boolean clamp) {
        /** Preserve the blur/clamp metadata and original resolution of SimpleTexture, including pack overrides. */
        static Spec atlas(ResourceLocation file) { return new Spec(file, 0, 0, GL11.GL_RGBA8, 0, false); }
        static Spec mip(ResourceLocation file, int levels) { return new Spec(file, 0, 0, GL11.GL_RGBA8, levels, false); }
        static Spec rgba(ResourceLocation file, int width, int height, boolean mip) {
            return new Spec(file, width, height, GL11.GL_RGBA8, mip ? 31 : 0, false);
        }
        static Spec rgb(ResourceLocation file, int width, int height, boolean mip, boolean clamp) {
            return new Spec(file, width, height, GL11.GL_RGB8, mip ? 31 : 0, clamp);
        }
    }

    // The worker compares only immutable descriptors. Context queries, ownership and
    // deletion stay on the render thread. No image, stream, pack or world is retained.
    record Sampling(Spec spec, String packId, boolean linear, boolean clamp) {}
    record Fingerprint(Sampling sampling, String sha256, int width, int height, int levels) {}
    record Context(long window, GLCapabilities caps) {
        static Context capture() { return new Context(GLFW.glfwGetCurrentContext(), GL.getCapabilities()); }
        boolean current() {
            return window != 0 && window == GLFW.glfwGetCurrentContext() && caps == GL.getCapabilities();
        }
    }

    record Stored(int id, Context context, Fingerprint fingerprint, long bytes) {
        boolean usable() { return context.current() && GL11.glIsTexture(id); }
        void release() {
            if (context.current()) GlStateManager._deleteTexture(id);
        }
    }

    /** Only the two generations of this asset may share a slot. Releasing either one
     * keeps its peer's identical handles intact, including on cancellation or failure. */
    static final class Bindings {
        final int[] ids;
        final Stored[] slots;
        Bindings(int size) {
            ids = new int[size];
            slots = new Stored[size];
        }
        void install(int slot, Stored map) {
            ids[slot] = map.id;
            slots[slot] = map;
        }
        long sharedBytes(Bindings other) {
            long bytes = 0;
            for (int i = 0; i < slots.length; i++)
                if (slots[i] != null && slots[i] == other.slots[i]) bytes += slots[i].bytes;
            return bytes;
        }
        void release(Bindings keep, Consumer<Stored> delete) {
            for (int i = 0; i < slots.length; i++) {
                Stored map = slots[i];
                if (map != null && (keep == null || keep.slots[i] != map)) delete.accept(map);
                slots[i] = null;
                ids[i] = 0;
            }
        }
    }

    private final int width, height, format, levels;
    private final Fingerprint fingerprint;
    private final boolean borrowed;
    private Context context;
    private final boolean linear, clamp;
    private NativeImage image;
    private int id, row;
    private static final int TARGET = GL11.GL_TEXTURE_2D;

    MachineTexture(ResourceProvider provider, Spec spec) throws IOException {
        this(provider, spec, null);
    }

    MachineTexture(ResourceProvider provider, Spec spec, Fingerprint previous) throws IOException {
        // Keep the public PNG name for resource packs. Only the bundled fallback uses VP8L.
        var override = provider.getResource(spec.file);
        boolean packed = override.isEmpty();
        var resource = packed ? provider.getResourceOrThrow(
                spec.file.withPath(path -> path.replace(".png", ".webp"))) : override.get();
        var metadata = spec.width == 0 && spec.mipLevels == 0
                ? resource.metadata().getSection(TextureMetadataSection.SERIALIZER).orElse(null) : null;
        linear = spec.mipLevels != 0 || metadata != null && metadata.isBlur();
        clamp = spec.clamp || metadata != null && metadata.isClamp();
        format = spec.format;
        var key = new Sampling(spec, resource.source() == null ? null : resource.sourcePackId(), linear, clamp);
        if (previous != null && key.packId != null && key.equals(previous.sampling)
                && digest(resource.open()).equals(previous.sha256)) {
            borrowed = true;
            fingerprint = previous;
            width = fingerprint.width;
            height = fingerprint.height;
            levels = fingerprint.levels;
            return;
        }
        borrowed = false;
        MessageDigest hash = sha256();
        NativeImage decoded = null;
        // Guard the native decoder before allocating RGBA pixels. A single override is bounded at 128 MiB.
        try (var in = new DataInputStream(new BufferedInputStream(new DigestInputStream(resource.open(), hash), 32768))) {
            in.mark(32);
            if (packed) {
                if (in.readInt() != 0x52494646) throw new IOException("Expected RIFF: " + spec.file);
                int size = Integer.reverseBytes(in.readInt());
                if (size < 18 || size > 48 << 20 || in.readLong() != 0x574542505650384cL)
                    throw new IOException("Expected single lossless WebP: " + spec.file);
                int length = Integer.reverseBytes(in.readInt());
                if (length < 5 || 12L + length + (length & 1) != size || in.readUnsignedByte() != 0x2f)
                    throw new IOException("Invalid VP8L chunk: " + spec.file);
                int dimensions = Integer.reverseBytes(in.readInt());
                width = (dimensions & 16383) + 1;
                height = ((dimensions >>> 14) & 16383) + 1;
                if (width > 4096 || height > 4096) throw new IOException("Oversize VP8L: " + spec.file);
            } else {
                if (in.readLong() != 0x89504e470d0a1a0aL || in.readInt() != 13 || in.readInt() != 0x49484452)
                    throw new IOException("Not a PNG: " + spec.file);
                width = in.readInt();
                height = in.readInt();
            }
            if (width <= 0 || height <= 0 || width > 16384 || height > 16384 || (long) width * height > 32L << 20
                    || spec.width != 0 && (spec.width != width || spec.height != height))
                throw new IOException("Invalid dimensions " + width + "x" + height + " for " + spec.file);
            in.reset();
            // Digest below mark/reset: every byte is hashed once on the ordinary decode.
            // Keep ownership until EOF even when the decoder closes early.
            var shield = new FilterInputStream(in) {
                @Override public void close() {}
            };
            if (packed) {
                try (var reader = WebPImageReader.open(shield)) {
                    if (reader.isAnimated() || reader.isLossy() || reader.getWidth() != width || reader.getHeight() != height)
                        throw new IOException("Unexpected WebP frame: " + spec.file);
                    var pixels = reader.readNextFrame().getArgbPixels();
                    decoded = new NativeImage(width, height, false);
                    for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                        int argb = pixels.get();
                        decoded.setPixelRGBA(x, y, (argb & 0xff00ff00) | ((argb & 255) << 16) | ((argb >>> 16) & 255));
                    }
                }
            } else decoded = NativeImage.read(NativeImage.Format.RGBA, shield);
            in.transferTo(OutputStream.nullOutputStream());
        } catch (IOException | RuntimeException | Error error) {
            if (decoded != null) decoded.close();
            throw error;
        }
        image = decoded;
        levels = Math.min(spec.mipLevels, 31 - Integer.numberOfLeadingZeros(Math.max(width, height)));
        fingerprint = new Fingerprint(key, HexFormat.of().formatHex(hash.digest()), width, height, levels);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static String digest(InputStream input) throws IOException {
        MessageDigest hash = sha256();
        try (input) {
            byte[] buffer = new byte[32768];
            for (int n; (n = input.read(buffer)) != -1;) hash.update(buffer, 0, n);
        }
        return HexFormat.of().formatHex(hash.digest());
    }

    long bytes() {
        long total = 0;
        // Conservatively charge four bytes even for RGB8; some drivers store a padding channel.
        for (int i = 0; i <= levels; i++) total += 4L * Math.max(1, width >> i) * Math.max(1, height >> i);
        return total;
    }

    /** Upload whole rows and restore the caller's texture unit, PBO and all unpack state touched by NativeImage. */
    boolean upload(long deadline) {
        if (borrowed) return true;
        if (id != 0 && !context.current()) throw new IllegalStateException("Texture upload changed GL context");
        int active = GlStateManager._getActiveTexture();
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int pbo = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int alignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int length = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int rows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int pixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        try {
            if (pbo != 0) GlStateManager._glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            if (id == 0) {
                context = Context.capture();
                id = GlStateManager._genTexture();
                GlStateManager._bindTexture(id);
                var caps = GL.getCapabilities();
                if (caps.OpenGL42 || caps.GL_ARB_texture_storage)
                    GL42.glTexStorage2D(TARGET, levels + 1, format, width, height);
                else GlStateManager._texImage2D(TARGET, 0, format, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
                GL11.glTexParameteri(TARGET, GL12.GL_TEXTURE_MAX_LEVEL, levels);
                if (System.nanoTime() >= deadline) return false;
            } else GlStateManager._bindTexture(id);
            int remaining = MachineUpload.FRAME_BYTES;
            while (row < height) {
                int count = Math.min(MachineUpload.SLICE / (width * 4), height - row);
                image.upload(0, 0, row, 0, row, width, count, linear, clamp, levels > 0, false);
                row += count;
                remaining -= count * width * 4;
                if (remaining < MachineUpload.SLICE || System.nanoTime() >= deadline) return false;
            }
            image.close();
            image = null;
            if (levels > 0) {
                GL11.glTexParameteri(TARGET, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
                GL11.glTexParameteri(TARGET, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL30.glGenerateMipmap(TARGET);
            }
            return true;
        } finally {
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, alignment);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, length);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, rows);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, pixels);
            if (pbo != 0) GlStateManager._glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, pbo);
            GlStateManager._bindTexture(previous);
            GlStateManager._activeTexture(active);
        }
    }

    Stored take(Stored previous) {
        if (borrowed) {
            if (previous == null || previous.fingerprint != fingerprint || !previous.usable())
                throw new IllegalStateException("Lost texture before reload commit");
            return previous;
        }
        Stored handle = new Stored(id, context, fingerprint, bytes());
        id = 0;
        return handle;
    }

    @Override public void close() {
        if (image != null) image.close();
        if (id != 0 && context.current()) GlStateManager._deleteTexture(id);
        image = null;
        id = 0;
    }
}

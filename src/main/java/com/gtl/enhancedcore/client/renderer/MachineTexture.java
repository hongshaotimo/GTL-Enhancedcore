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
import org.lwjgl.system.MemoryUtil;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.IntBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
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

    // Only immutable, hash-verified internal material maps can share a GL object. External
    // overrides retain their logical name and pack ID and never enter this table.
    private static final Map<Sampling, Stored> RESIDENT = new HashMap<>();

    private static Sampling internal(Spec spec, String blob) {
        return new Sampling(new Spec(null, spec.width, spec.height, spec.format, spec.mipLevels, spec.clamp),
                blob, spec.mipLevels != 0, spec.clamp);
    }

    static Stored pin(Spec spec) {
        String blob = FormedImages.known(spec.file);
        if (blob == null) return null;
        Stored map = RESIDENT.get(internal(spec, blob));
        if (map == null || !map.usable()) return null;
        map.pins++;
        return map;
    }

    static final class Stored {
        final int id;
        final Integer sampler;
        final Context context;
        final Fingerprint fingerprint;
        final long bytes;
        private int owners = 1, pins;

        Stored(int id, Context context, Fingerprint fingerprint, long bytes) {
            this.id = id;
            this.sampler = id;
            this.context = context;
            this.fingerprint = fingerprint;
            this.bytes = bytes;
        }
        long bytes() { return bytes; }
        Fingerprint fingerprint() { return fingerprint; }
        boolean usable() { return context.current() && GL11.glIsTexture(id); }
        Stored retain() {
            if (owners++ > 0) sharedBytes += bytes;
            return this;
        }
        void release() {
            if (--owners > 0) sharedBytes -= bytes;
            else disposeIfFree();
        }
        void unpin() {
            --pins;
            disposeIfFree();
        }
        private void disposeIfFree() {
            if (owners != 0 || pins != 0) return;
            if (fingerprint.sampling.spec.file == null) RESIDENT.remove(fingerprint.sampling, this);
            if (usable()) GlStateManager._deleteTexture(id);
        }
    }

    // Same-slot reloads keep one owner. Distinct assets each hold one owner. Short-lived
    // reservations protect an in-flight reuse from eviction without inflating the budget.
    private static long sharedBytes;
    static long sharedBytes() { return sharedBytes; }

    /** A reload transfers a slot's ownership when the old and new handle are identical. */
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
    // Packed inputs own a single native copy until the last upload slice or cancellation.
    private IntBuffer packedPixels;
    private int packedFormat = GL12.GL_BGRA;
    private int id, row;
    private static final int TARGET = GL11.GL_TEXTURE_2D;

    MachineTexture(ResourceProvider provider, Spec spec) throws IOException {
        this(provider, spec, null, null);
    }

    MachineTexture(ResourceProvider provider, Spec spec, Fingerprint previous, Fingerprint shared) throws IOException {
        // Resource packs keep the public PNG name. Only internal fallback streams are packed.
        var override = provider.getResource(spec.file);
        String blob = override.isEmpty() ? FormedImages.find(spec.file) : null;
        boolean packed = blob == null ? override.isEmpty() : blob.endsWith(".webp");
        var path = blob == null && packed ? spec.file.withPath(name -> name.replace(".png", ".webp")) : spec.file;
        var resource = blob != null ? null : packed ? provider.getResourceOrThrow(path) : override.get();
        var metadata = resource != null && spec.width == 0 && spec.mipLevels == 0
                ? resource.metadata().getSection(TextureMetadataSection.SERIALIZER).orElse(null) : null;
        linear = spec.mipLevels != 0 || metadata != null && metadata.isBlur();
        clamp = spec.clamp || metadata != null && metadata.isClamp();
        format = spec.format;
        var key = blob != null ? internal(spec, blob)
                : new Sampling(spec, resource.source() == null ? null : resource.sourcePackId(), linear, clamp);
        // An external override has its own live slot even if another machine pins the built-in blob.
        if (blob != null && shared != null) previous = shared;
        if (previous != null && key.packId != null && key.equals(previous.sampling)
                && (blob != null ? blob.startsWith(previous.sha256 + ".")
                        : digest(DecoderArchive.openSelected(path, resource)).equals(previous.sha256))) {
            borrowed = true;
            fingerprint = previous;
            width = fingerprint.width;
            height = fingerprint.height;
            levels = fingerprint.levels;
            return;
        }
        borrowed = false;
        if (blob != null && blob.endsWith(".rle")) {
            MaterialRuns.Frame frame;
            try (var stream = FormedImages.open(blob)) {
                frame = MaterialRuns.read(stream, blob);
            }
            width = frame.width();
            height = frame.height();
            if (spec.width != 0 && (width != spec.width || height != spec.height))
                throw new IOException("Invalid material dimensions for " + spec.file);
            levels = Math.min(spec.mipLevels, 31 - Integer.numberOfLeadingZeros(Math.max(width, height)));
            fingerprint = new Fingerprint(key, blob.substring(0, 64), width, height, levels);
            // MaterialRuns reuses its scratch array on the next read. Copy just the
            // valid prefix in one operation before handing it to the render thread.
            packedFormat = GL11.GL_RGBA;
            packedPixels = MemoryUtil.memAllocInt(width * height);
            try {
                packedPixels.put(frame.rgba(), 0, width * height).flip();
            } catch (RuntimeException | Error error) {
                MemoryUtil.memFree(packedPixels);
                throw error;
            }
            return;
        }
        MessageDigest hash = sha256();
        NativeImage decoded = null;
        // Guard the native decoder before allocating RGBA pixels. A single override is bounded at 128 MiB.
        String sha;
        boolean direct = packed && (blob != null || key.packId == null || "mod_resources".equals(key.packId)
                || "mod:gtl_enhancedcore".equals(key.packId));
        try (var in = new DataInputStream(new BufferedInputStream(new MaterialDigestInputStream(
                blob == null ? DecoderArchive.openSelected(path, resource) : FormedImages.open(blob), hash), direct ? 256 : 32768))) {
            in.mark(32);
            int length = 0;
            if (packed) {
                if (in.readInt() != 0x52494646) throw new IOException("Expected RIFF: " + spec.file);
                int size = Integer.reverseBytes(in.readInt());
                if (size < 18 || size > 48 << 20 || in.readLong() != 0x574542505650384cL)
                    throw new IOException("Expected single lossless WebP: " + spec.file);
                length = Integer.reverseBytes(in.readInt());
                if (length < 5 || 12L + length + (length & 1) != size || in.readUnsignedByte() != 0x2f)
                    throw new IOException("Invalid VP8L chunk: " + spec.file);
                int dimensions = Integer.reverseBytes(in.readInt());
                if ((dimensions >>> 29) != 0) throw new IOException("Unsupported VP8L version: " + spec.file);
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
            if (direct) {
                packedPixels = MemoryUtil.memAllocInt(width * height);
                MaterialWebP.decode(in, length - 5, width, height, packedPixels);
                if (((length & 1) != 0 && in.read() < 0) || in.read() != -1)
                    throw new IOException("Invalid VP8L extent: " + spec.file);
            } else {
                // Keep ordinary PNG and third-party resource packs on their existing readers.
                // Digest below mark/reset, including any trailing bytes after the decoder closes.
                in.reset();
                var shield = new FilterInputStream(in) {
                    @Override public void close() {}
                };
                if (packed) {
                    try (var reader = WebPImageReader.open(shield)) {
                        if (reader.isAnimated() || reader.isLossy() || reader.getWidth() != width || reader.getHeight() != height)
                            throw new IOException("Unexpected WebP frame: " + spec.file);
                        var pixels = reader.readNextFrame().getArgbPixels();
                        if (pixels.remaining() != width * height)
                            throw new IOException("Incomplete WebP frame: " + spec.file);
                        packedPixels = MemoryUtil.memAllocInt(width * height);
                        packedPixels.put(pixels).flip();
                    }
                } else decoded = NativeImage.read(NativeImage.Format.RGBA, shield);
                in.transferTo(OutputStream.nullOutputStream());
            }
            sha = HexFormat.of().formatHex(hash.digest());
            if (blob != null && !blob.startsWith(sha + ".")) throw new IOException("Corrupt material: " + spec.file);
        } catch (IOException | RuntimeException | Error error) {
            if (decoded != null) decoded.close();
            if (packedPixels != null) MemoryUtil.memFree(packedPixels);
            throw error;
        }
        image = decoded;
        levels = Math.min(spec.mipLevels, 31 - Integer.numberOfLeadingZeros(Math.max(width, height)));
        fingerprint = new Fingerprint(key, sha, width, height, levels);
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

    boolean borrowed() { return borrowed; }

    // REV takes the first channel from the low byte of each native int.
    // WebP supplies AARRGGBB (BGRA), while RLE1 supplies AABBGGRR (RGBA).
    private void uploadPacked(int count) {
        if (row == 0) {
            int mag = linear ? GL11.GL_LINEAR : GL11.GL_NEAREST;
            int min = levels == 0 ? mag : linear ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_NEAREST_MIPMAP_LINEAR;
            GlStateManager._texParameter(TARGET, GL11.GL_TEXTURE_MIN_FILTER, min);
            GlStateManager._texParameter(TARGET, GL11.GL_TEXTURE_MAG_FILTER, mag);
            if (clamp) {
                GlStateManager._texParameter(TARGET, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GlStateManager._texParameter(TARGET, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            }
        }
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._texSubImage2D(TARGET, 0, 0, row, width, count, packedFormat,
                GL12.GL_UNSIGNED_INT_8_8_8_8_REV, MemoryUtil.memAddress(packedPixels) + 4L * width * row);
    }

    private void freePixels() {
        if (image != null) image.close();
        if (packedPixels != null) MemoryUtil.memFree(packedPixels);
        image = null;
        packedPixels = null;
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
                if (packedPixels != null) uploadPacked(count);
                else image.upload(0, 0, row, 0, row, width, count, linear, clamp, levels > 0, false);
                row += count;
                remaining -= count * width * 4;
                if (remaining < MachineUpload.SLICE || System.nanoTime() >= deadline) return false;
            }
            freePixels();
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

    Stored take(Stored previous, Stored pinned) {
        if (borrowed) {
            if (previous != null && previous.fingerprint == fingerprint && previous.usable()) return previous;
            if (pinned != null && pinned.fingerprint == fingerprint && pinned.usable()) return pinned.retain();
            throw new IllegalStateException("Lost texture before reload commit");
        }
        Stored handle = new Stored(id, context, fingerprint, bytes());
        if (fingerprint.sampling.spec.file == null) {
            // Two consecutive slots may have been decoded before either upload completed.
            Stored existing = RESIDENT.get(fingerprint.sampling);
            if (existing != null && existing.usable()) {
                close();
                return existing == previous ? existing : existing.retain();
            }
            RESIDENT.put(fingerprint.sampling, handle);
        }
        id = 0;
        return handle;
    }

    @Override public void close() {
        freePixels();
        if (id != 0 && context.current()) GlStateManager._deleteTexture(id);
        id = 0;
    }
}

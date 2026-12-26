package com.gtl.enhancedcore.client.afterlight;

import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Sequential AV1/IVF. Only the bundled, fixed-rate, 10-bit 4:2:0 film is accepted. */
final class FilmDecoder implements AutoCloseable {
    static final int WIDTH = 1920, HEIGHT = 816, FPS = 30, FRAMES = 5850;
    // Retain a single independently coded safety image for each live shot. The
    // presentation clock always addresses the original 195 seconds at 30 Hz.
    private static final int[] CUTS = {1205, 1354, 1503, 1653, 1802, 1952, 2104, 2254, 2404, 2553,
            2702, 2854, 3004, 3154, 3306, 3441};
    private static final int TAIL = 3596;
    static final int STORED = FRAMES - TAIL + CUTS[0] + CUTS.length;

    // Only used in the live interval. Leave this shot's still at the front of the
    // decoder queue so a resource reload can fall back even halfway through a shot.
    static int shotStart(int frame) {
        int i = CUTS.length - 1;
        while (i > 0 && frame < CUTS[i]) i--;
        return CUTS[i];
    }

    static int timelineFrame(int stored) {
        if (stored < CUTS[0]) return stored;
        int shot = stored - CUTS[0];
        return shot < CUTS.length ? CUTS[shot] : TAIL + shot - CUTS.length;
    }

    static final String FILM = "/assets/gtl_enhancedcore/afterlight/film.ivf";
    private static final int MAX_PACKET = 4 * 1024 * 1024;
    private final FilmLibrary.Api api;
    private final DataInputStream file;
    private final Memory context = new Memory(8);
    private final Memory data = new Memory(128);
    private final byte[] scratch = new byte[65536];
    private Pointer decoder;
    private int packets, frames;
    private boolean draining;

    FilmDecoder(FilmLibrary.Api api, InputStream in) throws IOException {
        this.api = api;
        file = new DataInputStream(new BufferedInputStream(in, 128 * 1024));
        context.clear();
        data.clear();
        try (var settings = new Memory(256)) {
            var header = ByteBuffer.wrap(file.readNBytes(32)).order(ByteOrder.LITTLE_ENDIAN);
            if (header.remaining() != 32 || header.getInt() != 0x46494b44 || header.getInt() != 0x00200000 ||
                    header.getInt() != 0x31305641 || header.getShort() != WIDTH || header.getShort() != HEIGHT ||
                    header.getInt() != FPS || header.getInt() != 1 || header.getInt() != STORED)
                throw new IOException("Unexpected Afterlight IVF header");
            api.dav1d_default_settings(settings);
            // Dav1dSettings ABI 7: n_threads, max_frame_delay, frame_size_limit.
            settings.setInt(0, Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
            settings.setInt(4, 2);
            settings.setInt(20, WIDTH * HEIGHT);
            int result = api.dav1d_open(context, settings);
            if (result < 0) throw new IOException("dav1d_open " + result);
            decoder = context.getPointer(0);
        } catch (IOException | RuntimeException | LinkageError ex) {
            close();
            throw ex;
        }
    }

    private void readPacket() throws IOException {
        int n = Integer.reverseBytes(file.readInt());
        if (n <= 0 || n > MAX_PACKET || Long.reverseBytes(file.readLong()) != packets)
            throw new IOException("Invalid packet at " + packets);
        Pointer bytes = api.dav1d_data_create(data, n);
        if (bytes == null) throw new IOException("No space for AV1 packet");
        for (int off = 0; off < n;) {
            int count = Math.min(scratch.length, n - off);
            file.readFully(scratch, 0, count);
            bytes.write(off, scratch, 0, count);
            off += count;
        }
        packets++;
    }

    private static boolean again(int status) {
        return status == -11 || status == -35; // EAGAIN on Linux/Windows and Darwin
    }

    Picture next() throws IOException {
        if (frames == STORED) return null;
        var picture = new Memory(512);
        picture.clear();
        boolean transferred = false;
        try {
            while (true) {
                int rc = api.dav1d_get_picture(decoder, picture);
                if (rc == 0) {
                    var frame = new Picture(api, picture, timelineFrame(frames++));
                    transferred = true;
                    if (!frame.valid()) {
                        frame.close();
                        throw new IOException("Invalid decoded picture geometry");
                    }
                    return frame;
                }
                if (!again(rc)) throw new IOException("dav1d_get_picture " + rc);
                // The packet size is zero after the decoder has accepted ownership.
                if (data.getLong(8) == 0) {
                    if (packets == STORED) {
                        // After the last send, a threaded decoder can still hold delayed pictures.
                        // An additional get starts its end-of-stream drain. Only the next EAGAIN is final.
                        if (draining) throw new IOException("Short film at " + frames);
                        draining = true;
                        continue;
                    }
                    readPacket();
                }
                rc = api.dav1d_send_data(decoder, data);
                if (rc < 0 && !again(rc)) throw new IOException("dav1d_send_data " + rc);
            }
        } finally {
            if (!transferred) picture.close();
        }
    }

    @Override
    public void close() throws IOException {
        if (decoder != null) {
            api.dav1d_data_unref(data);
            api.dav1d_close(context);
            decoder = null;
        }
        data.close();
        context.close();
        file.close();
    }

    /** A picture owns a decoder reference until its upload or discard, even after the decoder closes. */
    record Picture(FilmLibrary.Api api, Memory memory, int index) implements AutoCloseable {
        // dav1d 1.5.5 picture.h, 64-bit: two headers, three data pointers, two byte strides, parameters.
        private boolean valid() {
            if (memory.getInt(56) != WIDTH || memory.getInt(60) != HEIGHT ||
                    memory.getInt(64) != 1 || memory.getInt(68) != 10) return false;
            for (int plane = 0; plane < 3; plane++) {
                long bytes = stride(plane);
                if (pointer(plane) == null || bytes < (plane == 0 ? WIDTH * 2 : WIDTH) ||
                        (bytes & 1) != 0 || bytes > 8192) return false;
            }
            return true;
        }

        private Pointer pointer(int plane) { return memory.getPointer(16L + 8L * plane); }
        long stride(int plane) { return memory.getLong(plane == 0 ? 40 : 48); }
        ByteBuffer pixels(int plane) {
            return pointer(plane).getByteBuffer(0, stride(plane) * (plane == 0 ? HEIGHT : HEIGHT / 2));
        }
        @Override
        public void close() {
            api.dav1d_picture_unref(memory);
            memory.close();
        }
    }
}

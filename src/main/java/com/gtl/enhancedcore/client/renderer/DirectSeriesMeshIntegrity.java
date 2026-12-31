package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Validates the reviewed SHM1 geometry irrespective of the lossless build transport. */
final class DirectSeriesMeshIntegrity {
    private DirectSeriesMeshIntegrity() {}

    @FunctionalInterface
    interface Reader {
        void read(DataInputStream input) throws IOException;
    }

    /** Owns the selected resource. The reader may only stage meshes on the current upload ticket.
     * No model can leave the loader until the complete SHM1 stream has been verified. */
    static void read(InputStream resource, int maxCompressed, int exactDecodedBytes,
                     String decodedSha256, Reader reader) throws IOException {
        var compressed = new Limit(resource, maxCompressed);
        try (resource; var decoded = PackedShm.openForUpload(compressed)) {
            var sha = MessageDigest.getInstance("SHA-256");
            var checked = new Limit(new DigestInputStream(decoded, sha), exactDecodedBytes);
            reader.read(new DataInputStream(checked));
            if (checked.remaining != 0 || checked.read() != -1
                    || !decodedSha256.equals(HexFormat.of().formatHex(sha.digest())))
                throw new IOException("Series mesh differs from its reviewed SHM1 geometry");
            // GZIP may stop at its trailer without consuming the whole selected resource.
            if (compressed.read() != -1) compressed.transferTo(OutputStream.nullOutputStream());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException(impossible);
        }
    }

    // Borrow the underlying stream. SHZ1 closes its gzip source during open, before
    // we can check the compressed tail. InputStream.skip also goes through read().
    private static final class Limit extends InputStream {
        private final InputStream source;
        private int remaining;

        Limit(InputStream source, int remaining) {
            this.source = source;
            this.remaining = remaining;
        }

        @Override public int available() throws IOException {
            return Math.min(source.available(), Math.max(0, remaining));
        }

        @Override public int read() throws IOException {
            // Remember overflow even if a gzip trailer probe swallows an IOException.
            if (remaining < 0) throw new IOException("Series mesh exceeds size limit");
            int b = source.read();
            if (b >= 0 && --remaining < 0) throw new IOException("Series mesh exceeds size limit");
            return b;
        }

        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            if (length == 0) return 0;
            if (remaining <= 0) return read();
            int n = source.read(bytes, offset, Math.min(length, remaining));
            if (n > 0) remaining -= n;
            return n;
        }
    }
}

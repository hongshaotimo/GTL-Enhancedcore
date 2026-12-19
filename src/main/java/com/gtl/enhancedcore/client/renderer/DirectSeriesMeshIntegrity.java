package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Validates the reviewed SHM1 geometry irrespective of the lossless build transport. */
final class DirectSeriesMeshIntegrity {
    private DirectSeriesMeshIntegrity() {}

    static byte[] read(InputStream resource, int maxCompressed, int exactDecodedBytes,
                       String decodedSha256) throws IOException {
        byte[] compressed = resource.readNBytes(maxCompressed + 1);
        if (compressed.length > maxCompressed) throw new IOException("Series mesh exceeds compressed size limit");
        try (var decoded = PackedShm.open(new ByteArrayInputStream(compressed))) {
            var sha = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32_768];
            int remaining = exactDecodedBytes;
            while (remaining > 0) {
                int n = decoded.readNBytes(buffer, 0, Math.min(remaining, buffer.length));
                if (n == 0) throw new IOException("Truncated series mesh");
                sha.update(buffer, 0, n);
                remaining -= n;
            }
            if (decoded.read() != -1 || !decodedSha256.equals(HexFormat.of().formatHex(sha.digest())))
                throw new IOException("Series mesh differs from its reviewed SHM1 geometry");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException(impossible);
        }
        return compressed;
    }
}

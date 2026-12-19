import io.airlift.compress.zstd.ZstdInputStream;
import org.glavo.webp.WebPImageReader;

import javax.imageio.ImageIO;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;
import java.util.zip.GZIPInputStream;

/** Build only. Check the actual JVM decoders, independently of the Python encoders and cache. */
final class PackTextures {
    static String hash(InputStream stream) throws IOException {
        try (stream) {
            var sha = MessageDigest.getInstance("SHA-256");
            try (var data = new DigestInputStream(stream, sha)) {
                data.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static void verifyPng(InputStream source, Path encoded, int error) throws IOException {
        if (error < 0 || error > 2) throw new IOException("Unknown grade");
        var png = ImageIO.read(source);
        try (var raw = Files.newInputStream(encoded); var reader = WebPImageReader.open(raw)) {
            int w = png.getWidth(), h = png.getHeight();
            if (reader.isAnimated() || reader.isLossy() || reader.getWidth() != w || reader.getHeight() != h)
                throw new IOException("Expected static VP8L at original resolution");
            var pixels = reader.readNextFrame().getArgbPixels();
            int step = error * 2 + 1;
            int[] row = new int[w];
            for (int y = 0; y < h; y++) {
                png.getRGB(0, y, w, 1, row, 0, w);
                for (int x = 0; x < w; x++) {
                    int expected = row[x] & 0xff000000;
                    for (int shift = 0; shift < 24; shift += 8) {
                        int channel = (row[x] >>> shift) & 255;
                        expected |= ((channel + error) / step * step) << shift;
                    }
                    if (expected != pixels.get()) throw new IOException("Pixel mismatch at " + x + "," + y);
                }
            }
        }
    }

    static String verifyMesh(InputStream source, Path encoded) throws IOException {
        String expected = hash(new GZIPInputStream(source, 32768));
        try (var input = new DataInputStream(new GZIPInputStream(Files.newInputStream(encoded), 32768))) {
            if (input.readInt() != 0x53485a31) throw new IOException("Expected SHZ1");
            byte[] frame = input.readNBytes((16 << 20) + 1);
            if (frame.length > (16 << 20) || !hash(new ZstdInputStream(new ByteArrayInputStream(frame))).equals(expected))
                throw new IOException("Model differs from verified SHP1: " + encoded);
            return hash(new ByteArrayInputStream(frame));
        }
    }
}

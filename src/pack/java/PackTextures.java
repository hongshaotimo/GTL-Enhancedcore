import io.airlift.compress.zstd.ZstdInputStream;
import org.glavo.webp.WebPImageReader;

import javax.imageio.ImageIO;
import java.io.*;
import java.nio.ByteBuffer;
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

    // Use the streaming implementation as an independent check of the game decoder.
    private static String verifyFrames(DataInputStream in, String expected) throws IOException {
        int count = in.readUnsignedShort();
        if (count < 1 || count > 64) throw new IOException("Invalid frame count");
        var table = ByteBuffer.allocate(6 + count * 40);
        table.putInt(0x53485a32).putShort((short) count);
        in.readFully(table.array(), 6, count * 40);
        try {
            var sha = MessageDigest.getInstance("SHA-256");
            var sum = MessageDigest.getInstance("SHA-256");
            byte[] digest = new byte[32], buf = new byte[32768];
            while (table.hasRemaining()) {
                int n = table.getInt(), size = table.getInt();
                if (n <= 0 || n > (4 << 20) - 64 || size <= 0 || size > (8 << 20) - 64)
                    throw new IOException("Invalid frame lengths");
                table.get(digest);
                byte[] frame = new byte[n];
                in.readFully(frame);
                if (!MessageDigest.isEqual(digest, sha.digest(frame)))
                    throw new IOException("Mesh frame changed");
                try (var stream = new ZstdInputStream(new ByteArrayInputStream(frame))) {
                    int produced = 0;
                    for (int read; (read = stream.read(buf)) != -1;) {
                        produced += read;
                        if (produced > size) throw new IOException("Mesh frame too long");
                        sum.update(buf, 0, read);
                    }
                    if (produced != size) throw new IOException("Incomplete mesh frame");
                }
            }
            if (in.read() != -1 || !HexFormat.of().formatHex(sum.digest()).equals(expected))
                throw new IOException("SHZ2 differs from verified SHP1");
            return HexFormat.of().formatHex(sha.digest(table.array()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static String verifyMesh(InputStream source, Path encoded) throws IOException {
        String expected = hash(new GZIPInputStream(source, 32768));
        try (var input = new DataInputStream(new GZIPInputStream(Files.newInputStream(encoded), 32768))) {
            int magic = input.readInt();
            if (magic == 0x53485a32) return verifyFrames(input, expected);
            if (magic != 0x53485a31) throw new IOException("Expected SHZ1 or SHZ2");
            byte[] frame = input.readNBytes((16 << 20) + 1);
            if (frame.length > (16 << 20) || !hash(new ZstdInputStream(new ByteArrayInputStream(frame))).equals(expected))
                throw new IOException("Model differs from verified SHP1: " + encoded);
            return hash(new ByteArrayInputStream(frame));
        }
    }
}

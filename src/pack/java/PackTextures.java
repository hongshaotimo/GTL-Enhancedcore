import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.SequenceInputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Build-only wire-format encoder. No image conversion, no ImageIO, no runtime dependencies.
 * Arguments: authored textures directory, generated textures directory, reviewed UTF-8 TSV.
 * TSV columns: filename, source SHA-256, unfiltered RGB(A) sample SHA-256, packed SHA-256. */
public final class PackTextures {
    private static final String GRANULES = "forge_of_the_antichrist_granules.png";
    private static final Map<String,Integer> STRATEGIES = Map.of(
            "arcanic_astrograph_primum.png", Deflater.DEFAULT_STRATEGY,
            "arcanic_astrograph_secundum.png", Deflater.DEFAULT_STRATEGY,
            "eye_of_harmony_population.png", Deflater.HUFFMAN_ONLY,
            "eye_of_harmony_arms.png", Deflater.FILTERED,
            GRANULES, Deflater.HUFFMAN_ONLY);
    private static final int IDAT = 0x49444154, HEADER = 33, END = 12;
    private record Profile(String input, String samples, String output) {}

    public static void main(String[] args) throws IOException {
        if (args.length != 3) throw new IllegalArgumentException("PackTextures <textures> <generated> <profiles.tsv>");
        Path source = Path.of(args[0]).toRealPath();
        Path generated = Files.createDirectories(Path.of(args[1])).toRealPath();
        require(!generated.startsWith(source) && !source.startsWith(generated), "Overlapping texture paths");
        var profiles = new LinkedHashMap<String,Profile>();
        for (String line : Files.readAllLines(Path.of(args[2]))) {
            String[] f = line.split("\t", -1);
            require(f.length == 4 && STRATEGIES.containsKey(f[0]) &&
                    f[1].matches("[0-9a-f]{64}") && f[2].matches("[0-9a-f]{64}") && f[3].matches("[0-9a-f]{64}"),
                    "Invalid texture profile");
            require(profiles.put(f[0], new Profile(f[1], f[2], f[3])) == null, "Duplicate texture profile");
        }
        require(profiles.keySet().equals(STRATEGIES.keySet()), "Incomplete texture profiles");
        for (var entry : profiles.entrySet()) {
            String name = entry.getKey();
            Path input = source.resolve(name), output = generated.resolve(name);
            if (!Files.exists(input)) continue; // the build copy spec also checks the authored file exists
            require(!Files.isSymbolicLink(output) && (!Files.exists(output) || !Files.isSameFile(input, output)),
                    "Invalid output: " + name);
            pack(name, input, output, entry.getValue());
        }
    }

    private static void pack(String name, Path input, Path output, Profile profile) throws IOException {
        byte[] src = Files.size(input) <= 48L << 20 ? Files.readAllBytes(input) : null;
        if (src == null || !sha(src).equals(profile.input) || !supported(src)) {
            // A changed asset is not an implicit authorization to transform its samples.
            Files.copy(input, output, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Original: " + name);
            return;
        }
        if (Files.isRegularFile(output) && Files.size(output) < src.length &&
                sha(Files.readAllBytes(output)).equals(profile.output)) {
            System.out.println("Cached: " + name);
            return;
        }
        byte[] encoded = encode(name, src);
        require(encoded.length < src.length && sha(encoded).equals(profile.output), "Unexpected packed bytes: " + name);
        verify(src, encoded, profile.samples);
        Files.write(output, encoded);
        System.out.println("Packed: " + name + " " + src.length + " -> " + encoded.length);
    }

    static String sha(byte[] bytes) { return HexFormat.of().formatHex(digest().digest(bytes)); }
    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private static void require(boolean ok, String message) throws IOException {
        if (!ok) throw new IOException(message);
    }

    // Pinned files only: one RGB/RGBA8 non-interlaced IHDR, consecutive IDAT blocks, IEND.
    private static boolean supported(byte[] data) {
        if (data.length < HEADER + END + 12) return false;
        ByteBuffer p = ByteBuffer.wrap(data);
        return p.getLong(0) == 0x89504e470d0a1a0aL && p.getInt(8) == 13 && p.getInt(12) == 0x49484452
                && p.getInt(16) > 0 && p.getInt(16) <= 4096 && p.getInt(20) > 0 && p.getInt(20) <= 4096
                && data[24] == 8 && (data[25] == 2 || data[25] == 6)
                && data[26] == 0 && data[27] == 0 && data[28] == 0
                && p.getInt(data.length-END) == 0 && p.getInt(data.length-8) == 0x49454e44;
    }

    private record Png(byte[] bytes, int width, int height, int channels, int compressed, int[] lengths) {
        static Png parse(byte[] data) throws IOException {
            require(supported(data), "Unsupported PNG");
            ByteBuffer in = ByteBuffer.wrap(data);
            var lengths = new ArrayList<Integer>();
            int total = 0;
            CRC32 crc = new CRC32();
            for (int at = 8; at < data.length;) {
                require(data.length - at >= 12, "Truncated chunk");
                int len = in.getInt(at);
                require(len >= 0 && len <= data.length - at - 12, "Bad chunk length");
                if (at != 8 && at != data.length - END) {
                    require(in.getInt(at+4) == IDAT && len <= data.length - END - at - 12, "Unexpected chunk");
                    lengths.add(len);
                    total += len;
                }
                crc.reset();
                crc.update(data, at+4, len+4);
                require((int) crc.getValue() == in.getInt(at+8+len), "PNG CRC");
                at += len + 12;
            }
            require(total > 0, "Missing IDAT");
            return new Png(data, in.getInt(16), in.getInt(20), data[25] == 2 ? 3 : 4,
                    total, lengths.stream().mapToInt(Integer::intValue).toArray());
        }

        InputStream packets() {
            var list = new ArrayList<ByteArrayInputStream>(lengths.length);
            int pos = HEADER;
            for (int len : lengths) {
                list.add(new ByteArrayInputStream(bytes, pos+8, len));
                pos += len + 12;
            }
            return new SequenceInputStream(Collections.enumeration(list));
        }

        byte[] replace(Compressed stream) {
            ByteBuffer out = ByteBuffer.allocate(bytes.length - compressed + stream.size());
            out.put(bytes, 0, HEADER);
            CRC32 crc = new CRC32();
            int total = 0, start = 0;
            for (int len : lengths) {
                total += len;
                int end = (int) ((long) total * stream.size() / compressed);
                out.putInt(end-start).putInt(IDAT);
                int type = out.position() - 4;
                out.put(stream.data(), start, end-start);
                crc.reset();
                crc.update(out.array(), type, 4 + end-start);
                out.putInt((int) crc.getValue());
                start = end;
            }
            return out.put(bytes, bytes.length-END, END).array();
        }
    }

    private static final class Compressed extends ByteArrayOutputStream {
        Compressed(int capacity) { super(capacity); }
        byte[] data() { return buf; }
    }

    private static int paeth(int a, int b, int c) {
        int pa = Math.abs(b-c), pb = Math.abs(a-c), pc = Math.abs(a+b-2*c);
        return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
    }

    /** One unfiltered row and one previous row. No color-space or alpha operation. */
    private static final class Rows extends InflaterInputStream {
        private final int channels;
        private byte[] previous, current;
        Rows(Png png) {
            super(png.packets());
            channels = png.channels;
            current = new byte[png.width * channels];
            previous = new byte[current.length];
        }

        byte[] next(OutputStream encoded, boolean keepOriginal) throws IOException {
            byte[] tmp = previous;
            previous = current;
            current = tmp;
            int filter = read();
            require(filter >= 0 && filter <= 4 && readNBytes(current, 0, current.length) == current.length,
                    "Invalid scanline");
            if (encoded != null && keepOriginal) {
                encoded.write(filter);
                encoded.write(current);
            }
            for (int i = 0; i < current.length; i++) {
                int left = i < channels ? 0 : current[i-channels] & 255;
                int above = previous[i] & 255;
                int predictor = switch (filter) {
                    case 0 -> 0;
                    case 1 -> left;
                    case 2 -> above;
                    case 3 -> (left + above) >>> 1;
                    default -> paeth(left, above, i < channels ? 0 : previous[i-channels] & 255);
                };
                current[i] += (byte) predictor;
                // This byte of the previous row is still needed by Paeth; refilter in the second pass.
            }
            if (encoded != null && !keepOriginal) {
                encoded.write(3);
                for (int i = 0; i < current.length; i++) {
                    int left = i < channels ? 0 : current[i-channels] & 255;
                    previous[i] = (byte) (current[i] - ((left + (previous[i] & 255)) >>> 1));
                }
                encoded.write(previous);
            }
            return current;
        }

        void finishRows() throws IOException {
            require(read() == -1 && inf.finished() && inf.getRemaining() == 0 && in.read() == -1, "Extra IDAT data");
        }
    }

    static byte[] encode(String name, byte[] bytes) throws IOException {
        Png png = Png.parse(bytes);
        int strategy = STRATEGIES.get(name);
        var deflater = new Deflater(strategy == Deflater.HUFFMAN_ONLY ? 1 : 6);
        deflater.setStrategy(strategy);
        var compressed = new Compressed(png.compressed);
        try (var rows = new Rows(png); var stream = new DeflaterOutputStream(compressed, deflater, 65536)) {
            for (int y = 0; y < png.height; y++) {
                // Only the reviewed granules profile keeps its existing edge-band predictors.
                boolean keep = name.equals(GRANULES) && (y < 384 || y >= png.height - 384);
                rows.next(stream, keep);
            }
            rows.finishRows();
        } finally {
            deflater.end();
        }
        return png.replace(compressed);
    }

    static void verify(byte[] source, byte[] encoded, String expectedSamples) throws IOException {
        Png before = Png.parse(source), after = Png.parse(encoded);
        require(Arrays.equals(source, 0, HEADER, encoded, 0, HEADER)
                && Arrays.equals(source, source.length-END, source.length, encoded, encoded.length-END, encoded.length)
                && before.lengths.length == after.lengths.length, "PNG metadata changed");
        MessageDigest hash = digest();
        try (var a = new Rows(before); var b = new Rows(after)) {
            for (int y = 0; y < before.height; y++) {
                byte[] row = a.next(null, false);
                require(Arrays.equals(row, b.next(null, false)), "Changed sample at row " + y);
                hash.update(row);
            }
            a.finishRows();
            b.finishRows();
        }
        require(HexFormat.of().formatHex(hash.digest()).equals(expectedSamples), "Sample digest mismatch");
    }
}

import org.glavo.webp.WebPImageReader;
import com.gtl.enhancedcore.client.renderer.MaterialDigestInputStream;
import com.gtl.enhancedcore.client.renderer.MaterialRuns;
import javax.imageio.ImageIO;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.zip.ZipFile;

/** Read back the shipped index and compare actual ARGB, including hidden RGB under zero alpha. */
public final class CheckFormedImages {
    private static final String ROOT = "data/gtl_enhancedcore/formed-images/";
    private static final String PREFIX = "assets/gtl_enhancedcore/";
    private static final String PNG = "textures/formed/[a-z0-9_]+/[a-z0-9_]+\\.png";

    private record Pin(String source, String packed) {}
    private record Atlas(String mode, String source, String packed) {}

    private static HashMap<String, Atlas> readAtlases(Path file) throws IOException {
        var result = new HashMap<String, Atlas>();
        for (String line : Files.readAllLines(file, StandardCharsets.US_ASCII)) {
            String[] f = line.split("\t", -1);
            if (f.length != 4 || !f[0].matches("textures/(?:formed/)?[a-z0-9_]+\\.png")
                    || !f[1].matches("half|gb|rgb|exact") || !f[2].matches("[0-9a-f]{64}")
                    || !f[3].matches("[0-9a-f]{64}")
                    || result.putIfAbsent(PREFIX + f[0], new Atlas(f[1], f[2], f[3])) != null)
                throw new IOException("Invalid atlas pin " + line);
        }
        return result;
    }

    private static void checkAtlas(ZipFile jar, ZipFile packed, String name, Atlas pin) throws IOException {
        String target = name.substring(0, name.length() - 4) + ".webp";
        var source = jar.getEntry(name);
        var encoded = packed.getEntry(target);
        if (encoded == null || jar.getEntry(target) != null || jar.getEntry(name + ".mcmeta") != null
                || jar.getEntry(target + ".mcmeta") != null
                || !pin.source().equals(PackTextures.hash(jar.getInputStream(source)))
                || !pin.packed().equals(PackTextures.hash(packed.getInputStream(encoded))))
            throw new IOException("Unexpected atlas replacement " + name);
        try (var raw = jar.getInputStream(source); var stream = packed.getInputStream(encoded);
             var decoder = WebPImageReader.open(stream)) {
            var original = ImageIO.read(raw);
            int w = original.getWidth(), h = original.getHeight();
            if (decoder.isLossy() || decoder.isAnimated() || decoder.getWidth() != w
                    || decoder.getHeight() != h || w > 4096 || h > 4096)
                throw new IOException("Atlas frame mismatch " + name);
            var actual = decoder.readNextFrame().getArgbPixels();
            int[] row = new int[w];
            for (int y = 0; y < h; y++) {
                original.getRGB(0, y, w, 1, row, 0, w);
                for (int x = 0; x < w; x++) {
                    int expected = switch (pin.mode()) {
                        case "exact" -> row[x];
                        case "gb" -> (row[x] & 0xffff0000) | (grade1(row[x]) & 0xffff);
                        case "half" -> y < h / 2 ? grade1(row[x]) : row[x];
                        case "rgb" -> grade1(row[x]);
                        default -> throw new IOException("Unknown atlas grade");
                    };
                    if (actual.get() != expected)
                        throw new IOException("Atlas mismatch " + name + " at " + x + "," + y);
                }
            }
        }
    }

    private static HashMap<String, Pin> readPins(Path file) throws IOException {
        var pins = new HashMap<String, Pin>();
        for (String line : Files.readAllLines(file, StandardCharsets.US_ASCII)) {
            String[] fields = line.split("\t", -1);
            if (fields.length != 3 || !fields[0].matches(PNG) || !fields[1].matches("[0-9a-f]{64}")
                    || !fields[2].matches("[0-9a-f]{64}")
                    || pins.putIfAbsent(fields[0], new Pin(fields[1], fields[2])) != null)
                throw new IOException("Invalid formed grade-1 pin " + line);
        }
        return pins;
    }

    private static int grade1(int argb) {
        int result = argb & 0xff000000;
        for (int shift = 0; shift < 24; shift += 8) {
            int channel = (argb >>> shift) & 255;
            result |= ((channel + 1) / 3 * 3) << shift;
        }
        return result;
    }

    public static void main(String[] args) throws IOException, java.security.NoSuchAlgorithmException {
        ImageIO.setUseCache(false);
        if (args.length < 3 || args.length > 5)
            throw new IOException("Expected original, packed, atlas count and optional material and atlas pins");
        var pins = args.length >= 4 ? readPins(Path.of(args[3])) : new HashMap<String, Pin>();
        var atlasPins = args.length == 5 ? readAtlases(Path.of(args[4])) : new HashMap<String, Atlas>();
        try (var jar = new ZipFile(args[0]); var packed = new ZipFile(args[1])) {
            var sources = new HashMap<String, String>();
            var paths = new HashSet<String>();
            long pixels = 0;
            int runs = 0, graded = 0;
            try (var reader = new BufferedReader(new InputStreamReader(
                    packed.getInputStream(packed.getEntry(ROOT + "index.tsv")), StandardCharsets.US_ASCII))) {
                for (String line; (line = reader.readLine()) != null;) {
                    String[] pair = line.split("\t", -1);
                    if (pair.length != 2 || !pair[0].matches(PNG)
                            || !pair[1].matches("[0-9a-f]{64}\\.(webp|png|rle)") || !paths.add(PREFIX + pair[0]))
                        throw new IOException("Invalid mapping " + line);
                    var png = jar.getEntry(PREFIX + pair[0]);
                    var encoded = packed.getEntry(ROOT + pair[1]);
                    if (png == null || encoded == null || packed.getEntry(png.getName()) != null
                            || jar.getEntry(png.getName() + ".mcmeta") != null)
                        throw new IOException("Invalid substitution " + line);
                    String hash = PackTextures.hash(jar.getInputStream(png));
                    var pin = pins.get(pair[0]);
                    boolean quantized = pin != null && hash.equals(pin.source());
                    if (quantized) {
                        if (!pair[1].equals(pin.packed() + ".webp"))
                            throw new IOException("Unexpected grade-1 blob " + line);
                        graded++;
                    }
                    // An identical PNG may also be used as an ungraded map at another path.
                    String key = quantized ? hash + ":grade1" : hash;
                    if (key.equals(sources.putIfAbsent(pair[1], key))) continue;
                    if (!pair[1].startsWith(PackTextures.hash(packed.getInputStream(encoded)) + "."))
                        throw new IOException("Bad blob address " + line);
                    if (pair[1].endsWith(".png")) {
                        if (!pair[1].equals(hash + ".png")) throw new IOException("PNG changed " + line);
                        continue;
                    }
                    if (pair[1].endsWith(".rle")) {
                        try (var raw = jar.getInputStream(png); var stream = packed.getInputStream(encoded)) {
                            var original = ImageIO.read(raw);
                            var frame = MaterialRuns.read(stream, pair[1]);
                            int w = original.getWidth(), h = original.getHeight();
                            if (frame.width() != w || frame.height() != h) throw new IOException("Bad run size " + line);
                            int[] row = new int[w];
                            for (int y = 0, at = 0; y < h; y++) {
                                original.getRGB(0, y, w, 1, row, 0, w);
                                for (int x = 0; x < w; x++) {
                                    int rgba = frame.rgba()[at++];
                                    int argb = (rgba & 0xff00ff00) | ((rgba & 255) << 16) | ((rgba >>> 16) & 255);
                                    if (argb != row[x]) throw new IOException("Run mismatch " + line);
                                }
                            }
                            pixels += (long) w * h;
                            runs++;
                        }
                        continue;
                    }
                    var digest = java.security.MessageDigest.getInstance("SHA-256");
                    try (var raw = jar.getInputStream(png);
                         var stream = new BufferedInputStream(new MaterialDigestInputStream(
                                 packed.getInputStream(encoded), digest), 32768);
                         var decoder = WebPImageReader.open(stream)) {
                        var original = ImageIO.read(raw);
                        int w = original.getWidth(), h = original.getHeight();
                        if (decoder.isLossy() || decoder.isAnimated() || decoder.getWidth() != w
                                || decoder.getHeight() != h || w > 4096 || h > 4096)
                            throw new IOException("Frame mismatch " + line);
                        var actual = decoder.readNextFrame().getArgbPixels();
                        int[] row = new int[w];
                        for (int y = 0; y < h; y++) {
                            original.getRGB(0, y, w, 1, row, 0, w);
                            for (int x = 0; x < w; x++)
                                if (actual.get() != (quantized ? grade1(row[x]) : row[x])) throw new IOException(
                                        "Pixel mismatch " + pair[0] + " at " + x + "," + y);
                        }
                        stream.transferTo(OutputStream.nullOutputStream());
                        if (!pair[1].equals(HexFormat.of().formatHex(digest.digest()) + ".webp"))
                            throw new IOException("Decoder skipped data in " + pair[0]);
                        pixels += (long) w * h;
                    }
                }
            }
            int atlases = 0, converted = 0;
            long atlasPixels = 0;
            for (var it = jar.entries(); it.hasMoreElements();) {
                String name = it.nextElement().getName();
                if (name.startsWith(PREFIX + "textures/") && name.endsWith(".png") && !paths.contains(name)) {
                    var retained = packed.getEntry(name);
                    if (retained == null && atlasPins.containsKey(name)) {
                        checkAtlas(jar, packed, name, atlasPins.get(name));
                        converted++;
                        continue;
                    }
                    if (retained == null || !PackTextures.hash(jar.getInputStream(jar.getEntry(name)))
                            .equals(PackTextures.hash(packed.getInputStream(retained))))
                        throw new IOException("Missing or changed PNG " + name);
                }
                if (!name.startsWith(PREFIX + "textures/") || !name.endsWith(".webp")) continue;
                var input = jar.getEntry(name);
                var output = packed.getEntry(name);
                if (output == null) throw new IOException("Missing WebP " + name);
                if (PackTextures.hash(jar.getInputStream(input)).equals(
                        PackTextures.hash(packed.getInputStream(output)))) continue;
                try (var raw = jar.getInputStream(input); var stream = packed.getInputStream(output);
                     var before = WebPImageReader.open(raw); var after = WebPImageReader.open(stream)) {
                    if (before.isLossy() || after.isLossy() || before.isAnimated() || after.isAnimated()
                            || before.getWidth() != after.getWidth() || before.getHeight() != after.getHeight()
                            || before.getWidth() > 4096 || before.getHeight() > 4096
                            || !before.readNextFrame().getArgbPixels().equals(after.readNextFrame().getArgbPixels()))
                        throw new IOException("Changed atlas pixels " + name);
                    atlases++;
                    atlasPixels += (long) before.getWidth() * before.getHeight();
                }
            }
            if (atlases != Integer.parseInt(args[2])) throw new IOException("Unexpected atlas count");
            System.out.printf("Verified %d grade-pinned atlas conversions%n", converted);
            System.out.printf("Verified %d repacked atlases, %d pixels, 0 differences%n", atlases, atlasPixels);
            System.out.printf("Verified %d run-length images%n", runs);
            System.out.printf("Verified %d mappings to %d blobs, %d decoded pixels, %d grade-1 mappings, 0 unexpected differences%n",
                    paths.size(), sources.size(), pixels, graded);
        } finally {
            MaterialRuns.releaseThread();
        }
    }
}

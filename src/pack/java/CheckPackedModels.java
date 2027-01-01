import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipFile;

/** Compare the game's framed decoder to the authored bytes before accepting a build. */
public final class CheckPackedModels {
    private static final String PREFIX = "assets/gtl_enhancedcore/models/formed/";

    private static byte[] read(InputStream in) throws IOException, NoSuchAlgorithmException {
        try (in) {
            var hash = MessageDigest.getInstance("SHA-256");
            new DigestInputStream(in, hash).transferTo(OutputStream.nullOutputStream());
            return hash.digest();
        }
    }

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[1]);
        int count = 0;
        try (var zip = new ZipFile(args[0])) {
            for (var it = zip.entries(); it.hasMoreElements();) {
                var entry = it.nextElement();
                if (!entry.getName().startsWith(PREFIX)) continue;
                String name = entry.getName().substring(PREFIX.length());
                if (!name.endsWith(".bin.gz") && !name.equals("create_aggregation.cal.gz")) continue;
                if (!name.matches("[a-z0-9_]+\\.(?:bin|cal)\\.gz") && !name.equals("large_gas_collector.far.bin.gz"))
                    throw new IOException("Bad model path");
                try (var original = Files.newInputStream(source.resolve(name))) {
                    byte[] expected = read(new GZIPInputStream(original, 32768));
                    byte[] actual = read(PackedShm.openForUpload(zip.getInputStream(entry)));
                    if (!Arrays.equals(expected, actual)) throw new IOException("Model mismatch: " + name);
                }
                count++;
            }
        }
        if (count == 0) throw new IOException("No models in production archive");
        System.out.println("Verified " + count + " model resources with the game decoder");
    }
}

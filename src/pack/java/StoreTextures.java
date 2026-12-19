import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Finish the remapped, unsigned production JAR. Never recompress unrelated entries.
 * Keep reviewed encodings separate from byte-identical changes to the outer ZIP method. */
public final class StoreTextures {
    private static final String PREFIX = "assets/gtl_enhancedcore/textures/";

    private record Entry(long size, long crc, int method) {}
    private record Pending(Path file, String hash) {}

    private static String hash(InputStream input) throws IOException {
        try (input) {
            var sha = MessageDigest.getInstance("SHA-256");
            var bytes = new byte[65536];
            for (int count; (count = input.read(bytes)) != -1;) sha.update(bytes, 0, count);
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static Map<String, Entry> inventory(ZipFile jar) throws IOException {
        var entries = new LinkedHashMap<String, Entry>();
        var zip = jar.entries();
        while (zip.hasMoreElements()) {
            var e = zip.nextElement();
            if (e.getName().matches("(?i)META-INF/[^/]+\\.(SF|RSA|DSA|EC)"))
                throw new IOException("Texture packing must precede signing");
            if (entries.put(e.getName(), new Entry(e.getSize(), e.getCrc(), e.getMethod())) != null)
                throw new IOException("Duplicate production entry: " + e.getName());
        }
        return entries;
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 4) throw new IllegalArgumentException("StoreTextures <jar> <textures> <generated> <profiles.tsv>");
        var archive = Path.of(args[0]);
        if (Files.isSymbolicLink(archive) || !archive.getFileName().toString().endsWith(".jar"))
            throw new IOException("Expected a direct Gradle output jar");
        var jobs = new LinkedHashMap<String, Pending>();
        Map<String, Entry> before;
        try (var jar = new ZipFile(archive.toFile())) {
            before = inventory(jar);
            for (String line : Files.readAllLines(Path.of(args[3]))) {
                String[] f = line.split("\t", -1);
                if (f.length != 4 || !f[0].matches("[a-z0-9_]+\\.png"))
                    throw new IOException("Invalid profile");
                String name = PREFIX + f[0];
                var entry = jar.getEntry(name);
                Path source = Path.of(args[1]).resolve(f[0]);
                if (Files.isRegularFile(source) != (entry != null)) throw new IOException("Stale texture: " + name);
                if (entry == null) continue;
                String raw = hash(Files.newInputStream(source)), current = hash(jar.getInputStream(entry));
                if (!raw.equals(f[1])) {
                    if (!raw.equals(current)) throw new IOException("Unreviewed texture changed: " + name);
                    continue;
                }
                if (current.equals(f[3]) && entry.getMethod() == ZipEntry.STORED) continue;
                Path generated = Path.of(args[2]).resolve(f[0]);
                if (!(raw.equals(current) || current.equals(f[3])) || !hash(Files.newInputStream(generated)).equals(f[3]))
                    throw new IOException("Stale packed asset: " + name);
                jobs.put(name, new Pending(generated, f[3]));
            }
            // Only direct, large PNGs whose *outer* DEFLATE expanded. Do not touch
            // texture contents, paths or metadata sidecars. Never replace a modded
            // payload with source data based solely on its path, CRC or size.
            for (String name : before.keySet()) {
                if (jobs.containsKey(name) || !name.startsWith(PREFIX)) continue;
                var entry = jar.getEntry(name);
                if (entry.getMethod() != ZipEntry.DEFLATED || entry.getSize() < (1L << 20)
                        || entry.getCompressedSize() <= entry.getSize()) continue;
                String leaf = name.substring(PREFIX.length());
                if (!leaf.matches("[a-z0-9_]+\\.png")) continue;
                Path source = Path.of(args[1]).resolve(leaf);
                if (!Files.isRegularFile(source) || Files.isSymbolicLink(source)) continue;
                String original = hash(jar.getInputStream(entry));
                if (original.equals(hash(Files.newInputStream(source)))) {
                    jobs.put(name, new Pending(source, original));
                }
            }
        }
        if (jobs.isEmpty()) return;
        Path stage = Files.createTempFile(archive.getParent(), "textures-", ".tmp");
        try {
            Files.copy(archive, stage, StandardCopyOption.REPLACE_EXISTING);
            try (var zip = FileSystems.newFileSystem(stage, Map.of("compressionMethod", "STORED", "useTempFile", "true"))) {
                for (var item : jobs.entrySet()) {
                    var path = zip.getPath("/" + item.getKey());
                    var time = Files.getLastModifiedTime(path);
                    Files.copy(item.getValue().file, path, StandardCopyOption.REPLACE_EXISTING);
                    Files.getFileAttributeView(path, BasicFileAttributeView.class).setTimes(time, time, time);
                }
            }
            try (var jar = new ZipFile(stage.toFile())) {
                var after = inventory(jar);
                if (!before.keySet().equals(after.keySet())) throw new IOException("Production entry set changed");
                for (String name : before.keySet()) {
                    Pending pending = jobs.get(name);
                    if (pending == null) {
                        if (!before.get(name).equals(after.get(name))) throw new IOException("Unrelated entry changed: " + name);
                    } else if (after.get(name).method != ZipEntry.STORED
                            || !hash(jar.getInputStream(jar.getEntry(name))).equals(pending.hash)) {
                        throw new IOException("Texture JAR validation failed: " + name);
                    }
                }
            }
            Files.move(stage, archive, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Stored " + jobs.size() + " verified texture streams");
        } finally {
            Files.deleteIfExists(stage);
        }
    }
}


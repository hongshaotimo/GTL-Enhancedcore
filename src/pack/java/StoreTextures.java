import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/** Only replaces verified entries in a private copy of the remapped production archive. */
public final class StoreTextures {
    private static final String PREFIX = "assets/gtl_enhancedcore/";
    private static final String TRUST = "data/gtl_enhancedcore/packed-meshes.sha256";
    private record Job(String source, String destination, Path blob, String digest) {}

    public static void main(String[] args) throws IOException {
        ImageIO.setUseCache(false);
        Path archive = Path.of(args[0]), cache = Path.of(args[1]);
        var jobs = new LinkedHashMap<String,Job>();
        var trusted = new TreeSet<String>();
        var entries = new HashSet<String>();
        try (var jar = new ZipFile(archive.toFile())) {
            jar.stream().forEach(e -> {
                if (e.getName().matches("(?i)META-INF/[^/]+\\.(RSA|DSA|EC|SF)"))
                    throw new IllegalStateException("Signed archive cannot be repacked");
                if (!e.isDirectory() && !entries.add(e.getName())) throw new IllegalStateException("Duplicate entry");
            });
            for (String row : Files.readAllLines(Path.of(args[2]))) {
                String[] f = row.split("\t");
                if (f.length != 5 || !f[0].matches("(textures/[a-z0-9_]+\\.png|models/formed/(?:[a-z0-9_]+\\.bin|large_gas_collector\\.far\\.bin|create_aggregation\\.cal)\\.gz)")
                        || !f[3].matches("[0-9a-f]{64}")) throw new IOException("Invalid packing manifest");
                String name = PREFIX + f[0];
                String output = name.replace(".png", ".webp");
                var file = cache.resolve(f[3]);
                var entry = jar.getEntry(name);
                if (entry == null || !f[2].equals(PackTextures.hash(jar.getInputStream(entry)))
                        || !f[4].equals(PackTextures.hash(Files.newInputStream(file)))
                        || jobs.containsKey(name) || !output.equals(name) && jar.getEntry(output) != null)
                    throw new IOException("Source or cache mismatch: " + name);
                try (var stream = jar.getInputStream(entry)) {
                    if (name.endsWith(".png")) PackTextures.verifyPng(stream, file, Integer.parseInt(f[1]));
                    else trusted.add(PackTextures.verifyMesh(stream, file));
                } catch (Exception e) {
                    throw new IOException("Java decoder failed for " + name, e);
                }
                jobs.put(name, new Job(name, output, file, f[4]));
                entries.remove(name);
                entries.add(output);
            }
        }
        Path stage = Files.createTempFile(archive.getParent(), "asset-stage-", ".tmp");
        try {
            Files.copy(archive, stage, StandardCopyOption.REPLACE_EXISTING);
            try (var fs = FileSystems.newFileSystem(stage, Map.of("compressionMethod","STORED","useTempFile","true"))) {
                for (var job : jobs.values()) {
                    var original = fs.getPath("/" + job.source);
                    var target = fs.getPath("/" + job.destination);
                    var timestamp = Files.getLastModifiedTime(original);
                    Files.copy(job.blob, target, StandardCopyOption.REPLACE_EXISTING);
                    Files.setLastModifiedTime(target, timestamp);
                    if (!target.equals(original)) {
                        // Resource.metadata() looks up the suffix of the resource actually opened.
                        // Keep .png.mcmeta for PNG overrides and mirror it for the bundled fallback.
                        var metadata = fs.getPath("/" + job.source + ".mcmeta");
                        if (Files.isRegularFile(metadata)) {
                            var copy = fs.getPath("/" + job.destination + ".mcmeta");
                            Files.copy(metadata, copy, StandardCopyOption.COPY_ATTRIBUTES);
                            entries.add(job.destination + ".mcmeta");
                        }
                        Files.delete(original); // staging ZIP entry only
                    }
                }
                var path = fs.getPath("/" + TRUST);
                Files.createDirectories(path.getParent());
                Files.writeString(path, String.join("\n", trusted) + "\n", StandardOpenOption.CREATE_NEW);
                Files.setLastModifiedTime(path, Files.getLastModifiedTime(fs.getPath("/META-INF/mods.toml")));
                entries.add(TRUST);
            }
            try (var jar = new ZipFile(stage.toFile())) {
                for (var e : Collections.list(jar.entries()))
                    if (!e.isDirectory() && !entries.remove(e.getName())) throw new IOException("Unexpected " + e.getName());
                if (!entries.isEmpty()) throw new IOException("Missing entries " + entries);
                for (var job : jobs.values())
                    if (!job.digest.equals(PackTextures.hash(jar.getInputStream(jar.getEntry(job.destination)))))
                        throw new IOException("Packed bytes changed: " + job.destination);
            }
            Files.move(stage, archive, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(stage);
        }
        System.out.println("Verified " + jobs.size() + " packed resources, " + trusted.size() + " unique Zstd directories");
    }
}

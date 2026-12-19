package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.mixin.gtceu.FactoryBlockPatternStorageMixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static java.nio.charset.StandardCharsets.US_ASCII;

/** Check the original line-oriented format independently of row packing. Pass --all for all files. */
public final class StructureStorageRegression {
    private static final Path ROOT = Path.of("src/main/resources/data/gtl_enhancedcore/structures");

    private StructureStorageRegression() {}

    public static int run() throws Exception {
        return run(ROOT, false);
    }

    public static void main(String[] args) throws Exception {
        Path root = args.length > 1 ? Path.of(args[1]) : ROOT;
        int checks = run(root, args.length > 0 && args[0].equals("--all"));
        System.out.println("Structure storage passed: " + checks + " cases");
    }

    private static int run(Path root, boolean all) throws Exception {
        int checks = 0;
        for (String nl : List.of("\n", "\r\n", "\r")) for (String tail : List.of("", nl))
            for (int width : new int[]{1, 7, 8, 9, 31, 32, 33, 511, 512}) {
                String line = " ".repeat(width - 1) + "X";
                String text = width + " 2 2" + nl + line + nl + line + nl + " ".repeat(width) + nl + line + tail;
                compare(compress(text), "width=" + width);
                checks++;
            }
        for (String bad : List.of("", "513 1 1\n", "512 512 512\n", "2 2 1\nXX\n", "2 1 1\nX\n",
                "2 1 1\nXXY\n", "2 1 1\nX\n\n", "2 1 1\nXX\n\n", "2 1 1\nXX\r\nextra")) {
            try {
                StructureData.read(new ByteArrayInputStream(compress(bad)));
                throw new AssertionError("Malformed geometry accepted: " + bad);
            } catch (IOException expected) { checks++; }
        }
        if (!StructurePatterns.required(null, 1, 2, 3) || !StructurePatterns.required("/not-cached", 1, 2, 3))
            throw new AssertionError("An unknown shell must be invalidated conservatively");
        symbolScan();
        checks += 2;
        try (var files = Files.walk(root)) {
            var sources = files.filter(p -> p.toString().endsWith(".pattern.gz")).sorted().toList();
            if (sources.isEmpty()) throw new AssertionError("Missing structure resources");
            Path largest = null;
            long largestCells = 0;
            for (Path p : sources) {
                if (all) {
                    compare(Files.readAllBytes(p), p.toString());
                    checks++;
                } else if (!root.relativize(p).startsWith("legacy")) {
                    try (var reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(p)), US_ASCII))) {
                        long cells = Arrays.stream(reader.readLine().split(" ")).mapToLong(Long::parseLong).reduce(1, (a, b) -> a * b);
                        if (cells > largestCells) { largestCells = cells; largest = p; }
                    }
                }
            }
            if (!all) {
                if (largest == null) throw new AssertionError("Missing active structure resources");
                compare(Files.readAllBytes(largest), largest.toString());
                checks++;
            }
        }
        return checks;
    }

    private static void compare(byte[] bytes, String name) throws IOException {
        var data = StructureData.read(new ByteArrayInputStream(bytes));
        var planes = new ArrayList<String[]>();
        data.forEachAisle(planes::add);
        try (var reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(bytes)), US_ASCII))) {
            var dimensions = Arrays.stream(reader.readLine().split(" ")).mapToInt(Integer::parseInt).toArray();
            int w = dimensions[0], h = dimensions[1], d = dimensions[2];
            if (planes.size() != d || data.required(-1, 0, 0) || data.required(0, -1, 0) || data.required(0, 0, -1)
                    || data.required(w, 0, 0) || data.required(0, h, 0) || data.required(0, 0, d))
                throw new AssertionError("Wrong geometry bounds: " + name);
            for (int z = 0; z < d; z++) {
                String[] rows = planes.get(z);
                if (rows.length != h) throw new AssertionError("Wrong height: " + name);
                for (int y = 0; y < h; y++) {
                    String line = reader.readLine();
                    if (line.length() != w || !line.equals(rows[y])) throw new AssertionError("Wrong row: " + name);
                    for (int x = 0; x < w; x++) if ((line.charAt(x) != ' ') != data.required(x, y, z))
                        throw new AssertionError("Wrong shell mask: " + name + " at " + x + "," + y + "," + z);
                }
            }
            if (reader.readLine() != null) throw new AssertionError("Ignored rows: " + name);
        }
        String original = planes.getFirst()[0];
        planes.getFirst()[0] = "changed";
        var second = new ArrayList<String[]>();
        data.forEachAisle(second::add);
        if (!second.getFirst()[0].equals(original)) throw new AssertionError("Mutable row leaked into cache");
    }

    private static void symbolScan() throws Exception {
        var type = FactoryBlockPatternStorageMixin.class;
        var scan = type.getDeclaredMethod("enhanced$scanSymbolsOnce", String.class, Operation.class);
        var release = type.getDeclaredMethod("enhanced$forgetRows", CallbackInfoReturnable.class);
        scan.setAccessible(true);
        release.setAccessible(true);
        var factory = new FactoryBlockPatternStorageMixin() {};
        Operation<char[]> original = args -> ((String) args[0]).toCharArray();
        String row = " X  C O ".repeat(8);
        if (!Arrays.equals(row.toCharArray(), (char[]) scan.invoke(factory, row, original))
                || ((char[]) scan.invoke(factory, new String(row), original)).length != 0)
            throw new AssertionError("Expected one unmodified symbol scan per distinct long row");
        release.invoke(factory, (Object) null);
        if (!Arrays.equals(row.toCharArray(), (char[]) scan.invoke(factory, row, original)))
            throw new AssertionError("A retained builder cannot retain the previous symbol index");
    }

    private static byte[] compress(String text) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var stream = new GZIPOutputStream(bytes)) { stream.write(text.getBytes(US_ASCII)); }
        return bytes.toByteArray();
    }
}

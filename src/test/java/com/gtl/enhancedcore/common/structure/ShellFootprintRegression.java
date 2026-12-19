package com.gtl.enhancedcore.common.structure;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.SplittableRandom;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Compare invalidations with actual packed GT aisles, including reversed schematic depth.
 * Runs headlessly, and must not be invoked from a live world. */
public final class ShellFootprintRegression {
    private ShellFootprintRegression() {}

    /** A server may never fire Forge UnWatch. Geometry can only subtract observed bits. */
    private static void checkWatchMasks() {
        var random = new SplittableRandom(671);
        int count = 0;
        for (int distance : new int[]{2, 8, 16, 26, 32}) {
            for (int i = 0; i < 10_000; i++) {
                int x = random.nextInt(-1_870_000, 1_870_000);
                int z = random.nextInt(-1_870_000, 1_870_000);
                int cx = (x + random.nextInt(-distance - 12, distance + 13)) >> 3;
                int cz = (z + random.nextInt(-distance - 12, distance + 13)) >> 3;
                long sent = i % 2 == 0 ? -1L : random.nextLong();
                long wanted = 0;
                for (int bit = 0; bit < 64; bit++) {
                    if (net.minecraft.server.level.ChunkMap.isChunkInRange((cx << 3) + bit % 8,
                            (cz << 3) + bit / 8, x, z, distance)) wanted |= 1L << bit;
                }
                long kept = ShellAudience.clip(ShellWatchGrid.cell(cx, cz), sent, x, z, distance);
                if (kept != (sent & wanted)) throw new AssertionError("Unexpected tracking mask");
                count++;
            }
        }
        // z=+400, distance 26. A stale controller subscription must not suppress a shell lease.
        for (int[] c : new int[][]{{0, -6}, {18, -7}, {7, 5}, {14, 5}}) {
            long bit = ShellWatchGrid.bit(c[0], c[1]);
            long kept = ShellAudience.clip(ShellWatchGrid.key(c[0], c[1]), bit, 9, 25, 26);
            if (kept != (c[1] == 5 ? bit : 0)) throw new AssertionError("Stale reverse-edge watch");
        }
        System.out.println("Shell watch reconciliation: " + count + " masks, four reverse-edge probes");
    }

    private static void checkDormantRules() throws Exception {
        // Distinct forced-air, unconstrained, exact-state and fluid policies.
        String row = "C.ASF DDV";
        var bytes = new java.io.ByteArrayOutputStream();
        try (var out = new java.util.zip.GZIPOutputStream(bytes)) {
            out.write((row.length() + " 1 1\n" + row).getBytes(StandardCharsets.US_ASCII));
        }
        var data = StructureData.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
        var empty = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var off = Blocks.REDSTONE_LAMP.defaultBlockState();
        var on = off.cycle(BlockStateProperties.LIT);
        var dry = Blocks.OAK_STAIRS.defaultBlockState();
        var wet = dry.setValue(BlockStateProperties.WATERLOGGED, true);
        // Forge initializes its per-state cache when registries freeze. Standalone
        // Bootstrap has no registry event; initialize the two fixture states explicitly.
        dry.initCache();
        wet.initCache();
        if (!wet.getFluidState().is(Fluids.WATER) || !dry.getFluidState().isEmpty())
            throw new AssertionError("standalone fixture did not initialize the fluid cache");
        for (int x = 0; x < row.length(); x++) {
            if (data.symbol(x, 0, 0) != row.charAt(x)) throw new AssertionError("packed symbol " + x);
        }
        // In this isolated Gradle process vanilla is named; GT and LDLib are SRG.
        // Exercise the state policy here; live GT factory inputs are checked by
        // StructureInventoryClientChecks under the actual Forge transformation.
        var rules = new ShellFootprint.Binding[128];
        rules['.'] = rules['V'] = ShellFootprint.Binding.AIR;
        rules['A'] = ShellFootprint.Binding.ANY;
        rules['S'] = new ShellFootprint.Binding(false, new BlockState[]{off}, null, null);
        rules['F'] = new ShellFootprint.Binding(false, null, new Fluid[]{Fluids.WATER}, null);
        if (!rules['.'].broken(empty, stone)) throw new AssertionError("required air filled");
        if (rules['.'].broken(empty, Blocks.CAVE_AIR.defaultBlockState())) throw new AssertionError("cave air");
        if (!rules['V'].broken(empty, wet)) throw new AssertionError("required air to waterlogged");
        if (rules['A'].broken(stone, empty)) throw new AssertionError("any");
        if (!rules['S'].broken(off, on) || rules['S'].broken(on, off)) throw new AssertionError("one valid lamp state");
        if (!rules['F'].broken(wet, dry) || rules['F'].broken(dry, wet))
            throw new AssertionError("waterlogged transition " + wet.getFluidState() + " to " + dry.getFluidState());
        if (!ShellFootprint.controllerChanged(stone, empty) || ShellFootprint.controllerChanged(off, on))
            throw new AssertionError("controller replacement");
        var dynamic = new ShellFootprint.Binding(false, new BlockState[]{off, on}, null, null);
        if (dynamic.broken(off, on) || dynamic.broken(on, off))
            throw new AssertionError("both states permitted");
        System.out.println("Shell dormant states: any/air, exact states, fluids, dynamic states");
    }

    public static void main(String[] args) throws Exception {
        if (net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get() == null)
            net.minecraftforge.fml.loading.FMLPaths.loadAbsolutePaths(java.nio.file.Files.createDirectories(
                    java.nio.file.Path.of("build", "tmp", "shellFootprintTest").toAbsolutePath().normalize()));
        else throw new IllegalStateException("Run in a standalone test JVM, not a game");
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        checkWatchMasks();
        checkDormantRules();
        long cells = 0, projections = 0;
        var rng = new SplittableRandom(7610);
        for (String name : new String[]{"arcanic_astrograph", "eye_of_harmony", "door_of_create",
                "forge_of_the_antichrist", "helioflare_power_forge", "heliofluix_melting_core",
                "heliofusion_exoticizer", "heliophase_leyline_crystallizer", "heliothermal_plasma_fabricator"}) {
            String path = "/data/gtl_enhancedcore/structures/gtl/" + name + ".pattern.gz";
            var data = StructurePatterns.data(path);
            var cached = StructurePatterns.cachedPath(name);
            if (cached == null) throw new AssertionError("missing template " + name);
            try (var input = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                    ShellFootprintRegression.class.getResourceAsStream(cached)), StandardCharsets.US_ASCII))) {
                var dim = input.readLine().split(" ");
                int w = Integer.parseInt(dim[0]), h = Integer.parseInt(dim[1]), d = Integer.parseInt(dim[2]);
                var rows = new String[h * d];
                int ox = -1, oy = -1, oz = -1;
                int occupied = 0;
                for (int z = 0; z < d; z++) for (int y = 0; y < h; y++) {
                    var row = rows[z*h+y] = input.readLine();
                    int pos = row.indexOf('@');
                    if (pos >= 0) { ox = pos; oy = y; oz = z; }
                    for (int x = 0; x < w; x++) {
                        boolean want = row.charAt(x) != ' ';
                        if (want) occupied++;
                        if (data.required(x, y, z) != want) throw new AssertionError("occupancy row " + name);
                        cells++;
                    }
                }
                if (ox < 0) throw new AssertionError("no controller " + name);
                var p = new BlockPos(-1601, 117, 1500322);
                for (var ax : Direction.values()) for (var ay : Direction.values()) for (var az : Direction.values()) {
                    if (ax.getAxis() == ay.getAxis() || ay.getAxis() == az.getAxis() || ax.getAxis() == az.getAxis()) continue;
                    var x = new BlockPos(ax.getNormal());
                    var y = new BlockPos(ay.getNormal());
                    var z = new BlockPos(az.getNormal());
                    var fp = new ShellFootprint(cached, p, x, y, z, ox, oy, oz, w, h, d, null);
                    if (!fp.required(p)) throw new AssertionError("controller absent " + name);
                    for (int i = 0; i < 1000; i++) {
                        int a = rng.nextInt(-1, w+1), b = rng.nextInt(-1, h+1), c = rng.nextInt(-1, d+1);
                        var at = p.relative(ax, a-ox).relative(ay, b-oy).relative(az, c-oz);
                        boolean want = a >= 0 && a < w && b >= 0 && b < h && c >= 0 && c < d
                                && rows[c*h+b].charAt(a) != ' ';
                        if (fp.required(at) != want) throw new AssertionError("inverse placement " + name);
                        projections++;
                    }
                }
                System.out.println(name + " controller aisle " + ox + "," + oy + "," + oz + " required " + occupied);
            }
        }
        System.out.println("ShellFootprintRegression PASS " + cells + " occupancy cells, " + projections + " placement probes");
    }
}

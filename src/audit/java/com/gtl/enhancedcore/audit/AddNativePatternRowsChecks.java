package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.common.structure.ResourcePatternRows;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/** Offline: compare the shipped GTCEu builder and the shared builder on the shipped ADD grids. */
public final class AddNativePatternRowsChecks {
    private static final int[][] AXIS_ORDERS = {{0,1,2}, {0,2,1}, {1,0,2}, {1,2,0}, {2,0,1}, {2,1,0}};

    public static void main(String[] args) throws Exception {
        try (var add = new ZipFile(args[0])) {
            check(add, "heart_of_the_cosmos", 54_054, 22_615);
            check(add, "apocalyptic_quantum_warp_matrix", 23_718, 5_974);
            check(add, "annihilate_generator", 12_208, 2_424);
        }
    }

    private static void check(ZipFile add, String id, int denseRows, int uniqueRows) throws Exception {
        String[][] aisles = readGrid(add, id);
        var factory = id.equals("apocalyptic_quantum_warp_matrix")
                ? FactoryBlockPattern.start(RelativeDirection.LEFT, RelativeDirection.BACK, RelativeDirection.DOWN)
                : FactoryBlockPattern.start();
        // No registry or world: use a distinct predicate identity for every symbol in the real geometry.
        for (String[] aisle : aisles) factory.aisle(aisle);
        @SuppressWarnings("unchecked")
        var symbols = (Map<Character, TraceabilityPredicate>) field(FactoryBlockPattern.class,"symbolMap").get(factory);
        for (String[] aisle : aisles) for (String row : aisle) for (int x = 0; x < row.length(); x++) {
            symbols.computeIfAbsent(row.charAt(x), symbol -> {
                var rule = new TraceabilityPredicate();
                rule.isController = symbol == '~';
                return rule;
            });
        }
        // Exercise nontrivial repeat prefix counts without altering either builder's grid.
        int[][] repetitions = ((List<?>) field(FactoryBlockPattern.class,"aisleRepetitions").get(factory)).toArray(int[][]::new);
        repetitions[0][1] = 3;
        var dense = factory.build();
        var shared = ResourcePatternRows.build(Arrays.asList(aisles), symbols, dense.structureDir, repetitions);
        var fresh = ResourcePatternRows.build(Arrays.asList(aisles), symbols, dense.structureDir, repetitions);
        var matches = field(BlockPattern.class,"blockMatches");
        var center = field(BlockPattern.class,"centerOffset");
        var a = (TraceabilityPredicate[][][]) matches.get(dense);
        var b = (TraceabilityPredicate[][][]) matches.get(shared);
        var c = (TraceabilityPredicate[][][]) matches.get(fresh);
        var identity = new IdentityHashMap<TraceabilityPredicate[], Boolean>();
        int visited = 0;
        for (int z = 0; z < a.length; z++) for (int y = 0; y < a[z].length; y++) {
            if (a[z][y].length != b[z][y].length || b[z][y] == c[z][y]) throw new AssertionError(id);
            for (int x = 0; x < a[z][y].length; x++) {
                if (a[z][y][x] != b[z][y][x]) throw new AssertionError(id + " predicate identity");
            }
            identity.put(b[z][y], Boolean.TRUE);
            visited++;
        }
        if (visited != denseRows || identity.size() != uniqueRows || shared.structureDir != dense.structureDir
                || !Arrays.deepEquals(shared.aisleRepetitions, dense.aisleRepetitions)
                || !Arrays.equals((int[]) center.get(dense), (int[]) center.get(shared))) throw new AssertionError(id);
        System.out.printf("%s: %d -> %d rows; predicate identities, directions, repeats and anchor match%n", id, visited, identity.size());
    }

    private static String[][] readGrid(ZipFile add, String id) throws Exception {
        var entry = add.getEntry("assets/gtladditions/structures/multiblock/" + id + ".bin");
        try (var in = new DataInputStream(add.getInputStream(entry))) {
            if (!Arrays.equals(in.readNBytes(7), "GTLASB3".getBytes(StandardCharsets.US_ASCII))
                    || in.readUnsignedByte() != 1 || !in.readUTF().equals(id)) throw new AssertionError(id);
            int[] order = AXIS_ORDERS[in.readUnsignedByte()];
            int d = in.readUnsignedShort(), h = in.readUnsignedShort(), w = in.readUnsignedShort();
            int count = in.readUnsignedShort();
            var dictionary = new byte[count][];
            for (int i = 0; i < count; i++) dictionary[i] = in.readNBytes(w);
            var encoded = new byte[d][h][];
            for (var plane : encoded) for (int y = 0; y < h; y++) {
                plane[y] = dictionary[count <= 256 ? in.readUnsignedByte() : in.readUnsignedShort()];
            }
            if (in.read() != -1) throw new AssertionError(id + " trailing data");
            int[] dims = new int[3], cell = new int[3];
            dims[order[0]] = d;
            dims[order[1]] = h;
            dims[order[2]] = w;
            var grid = new String[dims[0]][dims[1]];
            for (int z = 0; z < dims[0]; z++) for (int y = 0; y < dims[1]; y++) {
                var row = new byte[dims[2]];
                cell[0] = z;
                cell[1] = y;
                for (int x = 0; x < row.length; x++) {
                    cell[2] = x;
                    row[x] = encoded[cell[order[0]]][cell[order[1]]][cell[order[2]]];
                }
                grid[z][y] = new String(row, StandardCharsets.US_ASCII);
            }
            return grid;
        }
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        var result = owner.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }
}

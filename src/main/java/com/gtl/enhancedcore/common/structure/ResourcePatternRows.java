package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Compile each distinct resource row once, without sharing rows between builds. */
public final class ResourcePatternRows {
    private ResourcePatternRows() {}

    public static BlockPattern build(List<String[]> aisles, Map<Character, TraceabilityPredicate> symbols,
                                     RelativeDirection[] directions, int[][] repetitions) {
        var rows = new HashMap<String, Row>();
        var matches = new TraceabilityPredicate[aisles.size()][][];
        int[] center = new int[5];
        int minBefore = 0, maxBefore = 0;
        for (int z = 0; z < matches.length; z++) {
            String[] aisle = aisles.get(z);
            var plane = matches[z] = new TraceabilityPredicate[aisle.length][];
            for (int y = 0; y < plane.length; y++) {
                Row row = rows.computeIfAbsent(aisle[y], line -> compile(line, symbols));
                plane[y] = row.cells();
                // Match GTCEu's last controller in scan order, with repetitions strictly before its aisle.
                if (row.controllerX() >= 0) center = new int[]{row.controllerX(), y, z, minBefore, maxBefore};
            }
            minBefore += repetitions[z][0];
            maxBefore += repetitions[z][1];
        }
        return new BlockPattern(matches, directions, repetitions, center);
    }

    private static Row compile(String line, Map<Character, TraceabilityPredicate> symbols) {
        var cells = new TraceabilityPredicate[line.length()];
        int controller = -1;
        for (int x = 0; x < cells.length; x++) {
            cells[x] = symbols.get(line.charAt(x));
            if (cells[x].isController) controller = x;
        }
        return new Row(cells, controller);
    }

    private record Row(TraceabilityPredicate[] cells, int controllerX) {}
}

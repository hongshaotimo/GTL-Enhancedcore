package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;

/** Compile each distinct row once per factory build. Published rows are read-only, including repeat groups. */
public final class ResourcePatternRows {
    private ResourcePatternRows() {}

    public static BlockPattern build(List<String[]> aisles, Map<Character, TraceabilityPredicate> symbols,
                                     RelativeDirection[] directions, int[][] repetitions) {
        var rows = new HashMap<String, Row>();
        Function<String, Row> compiler = line -> compile(line, symbols);
        var matches = new TraceabilityPredicate[aisles.size()][][];
        int[] center = new int[5];
        int minBefore = 0, maxBefore = 0;
        for (int z = 0; z < matches.length; z++) {
            String[] aisle = aisles.get(z);
            var plane = matches[z] = new TraceabilityPredicate[aisle.length][];
            for (int y = 0; y < plane.length; y++) {
                Row row = rows.computeIfAbsent(aisle[y], compiler);
                plane[y] = row.cells();
                // Match GTCEu's last controller in scan order, with repetitions strictly before its aisle.
                if (row.controllerX() >= 0) center = new int[]{row.controllerX(), y, z, minBefore, maxBefore};
            }
            minBefore += repetitions[z][0];
            maxBefore += repetitions[z][1];
        }
        return new BlockPattern(matches, directions, repetitions, center);
    }

    /** Position-independent rule changes only. Preserve quota identity and do not expand repeated rows. */
    public static BlockPattern remap(BlockPattern source, UnaryOperator<TraceabilityPredicate> change) {
        var cells = ((BlockPatternAccessor) source).gtlEnhancedcore$getBlockMatches();
        var copy = cells.clone();
        var rules = new IdentityHashMap<TraceabilityPredicate, TraceabilityPredicate>();
        var rows = new IdentityHashMap<TraceabilityPredicate[], TraceabilityPredicate[]>();
        boolean changed = false;
        for (int z = 0; z < cells.length; z++) for (int y = 0; y < cells[z].length; y++) {
            var row = cells[z][y];
            var mapped = rows.get(row);
            if (mapped == null) {
                mapped = row;
                for (int x = 0; x < row.length; x++) {
                    var rule = rules.computeIfAbsent(row[x], change);
                    if (row[x] == rule) continue;
                    if (mapped == row) mapped = row.clone();
                    mapped[x] = rule;
                }
                rows.put(row, mapped);
            }
            if (mapped == row) continue;
            if (copy[z] == cells[z]) copy[z] = cells[z].clone();
            copy[z][y] = mapped;
            changed = true;
        }
        return changed ? rebuild(source, copy) : source;
    }

    /** Replacing predicates does not change the axes, anchor, or the sequence of grouped aisles. */
    public static BlockPattern rebuild(BlockPattern source, TraceabilityPredicate[][][] cells) {
        var center = ((BlockPatternAccessor) source).enhanced$getCenterOffset().clone();
        BlockPattern result = source instanceof AdvancedBlockPattern
                ? new AdvancedBlockPattern(cells, source.structureDir, source.aisleRepetitions, center)
                : new BlockPattern(cells, source.structureDir, source.aisleRepetitions, center);
        var groups = ((org.gtlcore.gtlcore.api.pattern.BlockPatternAccessor) source).gtlcore$groups();
        if (groups != null) ((org.gtlcore.gtlcore.api.pattern.BlockPatternAccessor) result).gtlcore$setGroups(groups);
        return GtlMegastructurePatterns.inheritBlueprint(source, result);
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

package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Loads immutable geometry once and creates a fresh predicate builder for every definition. */
public final class StructurePatterns {
    private static final Map<String, StructureData> CACHE = new ConcurrentHashMap<>();

    private StructurePatterns() {}

    public static FactoryBlockPattern start(String resource) {
        FactoryBlockPattern builder = FactoryBlockPattern.start();
        data(resource).forEachAisle(builder::aisle);
        // Spaces accept air and existing blocks in the stored structure.
        builder.where(' ', com.gregtechceu.gtceu.api.pattern.Predicates.any());
        return builder;
    }

    public static int[] minimumRepetitions(int[][] aisleRepetitions) {
        int[] minimums = new int[aisleRepetitions.length];
        for (int aisle = 0; aisle < aisleRepetitions.length; aisle++) {
            int[] range = aisleRepetitions[aisle];
            if (range == null || range.length < 2 || range[0] < 1 || range[1] < range[0])
                throw new IllegalArgumentException("Invalid aisle repetition range");
            minimums[aisle] = range[0];
        }
        return minimums;
    }

    static StructureData data(String resource) {
        return CACHE.computeIfAbsent(resource, path -> {
            try {
                return StructureData.read(StructurePatterns.class.getResourceAsStream(path));
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot load multiblock geometry " + path, e);
            }
        });
    }
}

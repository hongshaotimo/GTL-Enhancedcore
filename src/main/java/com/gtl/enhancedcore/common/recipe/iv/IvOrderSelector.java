package com.gtl.enhancedcore.common.recipe.iv;

import it.unimi.dsi.fastutil.ints.IntArrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Round robin in canonical UUID text order, without formatting UUIDs in the sort comparator.
 * Each controller owns independent admission, running and delivery cursors. Only the permutation
 * is reusable: every result is built from the current, fully checked list, never an old job.
 */
public final class IvOrderSelector<T> {
    private static final int CACHE_LIMIT = 16_384;
    private UUID last;
    private UUID[] keys;
    private int[] order;

    public Set<T> select(List<T> candidates, int requested, Function<T, UUID> identity) {
        if (candidates == null || candidates.isEmpty()) {
            keys = null;
            order = null;
            return Set.of(); // Keep the cursor across idle ticks, as for ordinary recipe selection.
        }
        int size = candidates.size();
        UUID[] ids = keys;
        int[] sorted = order;
        if (!matches(candidates, identity)) {
            ids = new UUID[size];
            sorted = new int[size];
            for (int i = 0; i < size; i++) {
                ids[i] = identity.apply(candidates.get(i));
                sorted[i] = i;
            }
            sort(ids, sorted);
            keys = size <= CACHE_LIMIT ? ids : null;
            order = size <= CACHE_LIMIT ? sorted : null;
        }

        int start = 0;
        if (last != null) {
            int high = size;
            while (start < high) {
                int mid = (start + high) >>> 1;
                if (compare(ids[sorted[mid]], last) <= 0) start = mid + 1;
                else high = mid;
            }
            if (start == size) start = 0;
        }
        int count = Math.min(size, Math.max(1, requested));
        Set<T> selected = LinkedHashSet.newLinkedHashSet(count);
        for (int i = 0; i < count; i++) {
            int index = sorted[start];
            selected.add(candidates.get(index));
            last = ids[index];
            if (++start == size) start = 0;
        }
        return selected;
    }

    private boolean matches(List<T> candidates, Function<T, UUID> identity) {
        if (keys == null || keys.length != candidates.size()) return false;
        for (int i = 0; i < keys.length; i++)
            if (!keys[i].equals(identity.apply(candidates.get(i)))) return false;
        return true;
    }

    private static void sort(UUID[] keys, int[] order) {
        IntArrays.quickSort(order, (a, b) -> {
            int comparison = compare(keys[a], keys[b]);
            // Distinct buffers may carry equal IDs. Preserve stable encounter order for ties.
            return comparison == 0 ? Integer.compare(a, b) : comparison;
        });
    }

    private static int compare(UUID a, UUID b) {
        // Fixed-width hexadecimal with identical hyphen positions. UUID.compareTo is signed.
        int high = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return high != 0 ? high : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
    }
}

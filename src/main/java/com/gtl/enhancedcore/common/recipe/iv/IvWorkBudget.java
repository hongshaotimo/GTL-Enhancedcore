package com.gtl.enhancedcore.common.recipe.iv;

import com.gtl.enhancedcore.common.util.FairRecipeSelector;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

public final class IvWorkBudget {
    public static final int DELIVERY_JOBS_PER_TICK = 16;
    public static final int TRANSFERS_PER_JOB = 4;
    public static final int OUTPUT_RETRY_TICKS = 5;

    private IvWorkBudget() {}

    /** After a full delivery window, move only its undelivered keys behind the unvisited suffix. */
    static <K> void rotateOutputs(Map<K, Long> pending, int initialSize) {
        int unvisited = initialSize - TRANSFERS_PER_JOB;
        if (unvisited <= 0) return;
        // IvJob.pending is a LinkedHashMap, including after NBT restore. Do not mutate
        // encounter order until the engine has finished iterating the current window.
        var ordered = (SequencedMap<K, Long>) pending;
        for (int left = pending.size() - unvisited; left > 0; left--) {
            var first = ordered.firstEntry();
            ordered.putLast(first.getKey(), first.getValue());
        }
    }

    public static <T> Set<T> deliveries(List<T> pending, IvOrderSelector<T> selector, Function<T, UUID> identity) {
        return selector.select(pending, DELIVERY_JOBS_PER_TICK, identity);
    }

    public static <T> Set<T> deliveries(Collection<T> pending, FairRecipeSelector<T> selector, Function<T, String> identity) {
        return selector.select(pending, DELIVERY_JOBS_PER_TICK, identity);
    }
}

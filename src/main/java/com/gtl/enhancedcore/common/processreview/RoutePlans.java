package com.gtl.enhancedcore.common.processreview;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.stacks.AEKey;
import java.util.*;

/** Immutable publication for AE calculation workers. Never access a level, player or inventory here. */
public final class RoutePlans {
    private RoutePlans() {}
    record Link(ICraftingService service, IPatternDetails old, IPatternDetails replacement) {}
    private static volatile Map<ICraftingService, Map<AEKey, Map<IPatternDetails, IPatternDetails>>> active = Map.of();

    static void publish(Collection<Link> links) {
        var byService = new IdentityHashMap<ICraftingService,Map<AEKey,Map<IPatternDetails,IPatternDetails>>>();
        for (var link : links) {
            var key = link.old.getPrimaryOutput().what();
            byService.computeIfAbsent(link.service, k -> new HashMap<>())
                    .computeIfAbsent(key, k -> new HashMap<>()).put(link.old, link.replacement);
        }
        active = byService;
    }

    public static Collection<IPatternDetails> select(ICraftingService service, AEKey key, Collection<IPatternDetails> candidates) {
        if (candidates.size() < 2) return candidates;
        var products = active.get(service);
        if (products == null) return candidates;
        var pairs = products.get(key);
        if (pairs == null) return candidates;
        // The plan may have a narrower candidate set than the grid. Never suppress its only viable source.
        var present = candidates.size() > 8 ? new HashSet<>(candidates) : candidates;
        List<IPatternDetails> result = null;
        for (var old : candidates) {
            var replacement = pairs.get(old);
            if (replacement != null && present.contains(replacement) && !pairs.containsKey(replacement)) {
                if (result == null) result = new ArrayList<>(candidates);
                result.remove(old);
            }
        }
        return result == null || result.isEmpty() ? candidates : result;
    }
}

package com.gtl.enhancedcore.common.recipe;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The pack assigns the third number only to drilling variants. Some plain routes also output fluids. */
record LargeFragmentDrillRoutes(Map<ResourceLocation, List<GTRecipe>> alternatives, Set<ResourceLocation> drilling) {
    private static final Pattern FAMILY = Pattern.compile(
            "gtceu:fragment_world_collection/sky_block_digging_([1-9][0-9]*)_[1-9][0-9]*(?:_([1-5]))?");

    static LargeFragmentDrillRoutes index(List<GTRecipe> recipes) {
        var minerals = new HashMap<ResourceLocation, String>();
        var drills = new ArrayList<GTRecipe>();
        var ids = new HashSet<ResourceLocation>();
        var worlds = new HashMap<String, List<GTRecipe>>();
        for (var recipe : recipes) {
            var match = FAMILY.matcher(recipe.id.toString());
            if (!match.matches()) continue;
            if (match.group(2) == null) {
                minerals.put(recipe.id, match.group(1));
            } else {
                drills.add(recipe);
                ids.add(recipe.id);
                worlds.computeIfAbsent(match.group(1), ignored -> new ArrayList<>()).add(recipe);
            }
        }
        var byMineral = new HashMap<ResourceLocation, List<GTRecipe>>();
        minerals.forEach((id, world) -> {
            var same = worlds.getOrDefault(world, List.of());
            // Check the usual single-fragment case first. In a mixed bus a different
            // fragment can also supply a complete gas recipe, even if this one has none.
            var candidates = new ArrayList<>(same);
            for (var drill : drills) if (!same.contains(drill)) candidates.add(drill);
            byMineral.put(id, List.copyOf(candidates));
        });
        return new LargeFragmentDrillRoutes(Map.copyOf(byMineral), Set.copyOf(ids));
    }
}

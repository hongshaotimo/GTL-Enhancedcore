package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.galaxy.GalaxyConnectionHatch;
import java.util.IdentityHashMap;
import java.util.stream.Stream;

/** Admit the target at existing input ports without spending their material quotas. */
public final class GalaxyConnectionPatterns {
    private GalaxyConnectionPatterns() {}

    public static BlockPattern extend(BlockPattern source) {
        var target = GTLEnhancedcoreMachines.getGalaxyTargetHatch().getBlock();
        var candidates = new IdentityHashMap<SimplePredicate, Integer>();
        // Offer the target as a selectable alternative without replacing native preview hatches.
        var targetRule = Predicates.blocks(target).setPreviewCount(0);
        return ResourcePatternRows.remap(source, original -> {
            if (original.isController) return original;
            int flags = Stream.concat(original.common.stream(), original.limited.stream())
                    .mapToInt(part -> candidates.computeIfAbsent(part, predicate -> {
                        int found = 0;
                        if (predicate.candidates == null) return found;
                        for (var info : predicate.candidates.get()) {
                            var block = info.getBlockState().getBlock();
                            if (block == target) found |= 2;
                            else if (!GalaxyConnectionHatch.isConnectionPortBlock(block)
                                    && (PartAbility.IMPORT_ITEMS.isApplicable(block)
                                    || PartAbility.IMPORT_FLUIDS.isApplicable(block))
                                    // Dual-purpose ME parts also occur in output-only predicates.
                                    && !PartAbility.EXPORT_ITEMS.isApplicable(block)
                                    && !PartAbility.EXPORT_FLUIDS.isApplicable(block)) found |= 1;
                        }
                        return found;
                    })).reduce(0, (left, right) -> left | right);
            return flags == 1 ? original.or(targetRule) : original;
        });
    }
}

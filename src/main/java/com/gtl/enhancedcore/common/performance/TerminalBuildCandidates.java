package com.gtl.enhancedcore.common.performance;

import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.apache.commons.lang3.ArrayUtils;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

/** Same three passes as GTLCore 1.2.3.4 autoBuild. Keep the counts across tick boundaries,
 * not across builds. Only upstream-marked stable suppliers are memoized by buildCandidates. */
final class TerminalBuildCandidates {
    private static final BlockInfo[] EMPTY = new BlockInfo[0];
    private final Map<Supplier<BlockInfo[]>, BlockInfo[]> fixed = new IdentityHashMap<>();
    private final Object2IntOpenHashMap<SimplePredicate> global, layer;
    private final AutoBuildSetting setting;
    private final TerminalBuildLimits occupied;
    private int lastLayer = -1;

    TerminalBuildCandidates(MultiblockState temporary, AutoBuildSetting setting, TerminalBuildLimits occupied) {
        global = new Object2IntOpenHashMap<>(temporary.getGlobalCount());
        layer = new Object2IntOpenHashMap<>(temporary.getLayerCount());
        this.setting = setting;
        this.occupied = occupied;
    }

    void afterCensus() { occupied.seedGlobal(global); }

    private boolean room(SimplePredicate rule, int expandedLayer) {
        return (rule.maxCount < 0 || global.getInt(rule) < rule.maxCount && occupied.global(rule) < rule.maxCount)
                && (rule.maxLayerCount < 0 || layer.getInt(rule) < rule.maxLayerCount
                && occupied.layer(rule, expandedLayer) < rule.maxLayerCount);
    }

    private BlockInfo[] candidates(SimplePredicate rule) {
        return TerminalBuildPatternAccessor.enhanced$candidates(fixed, rule.candidates);
    }

    private boolean allowed(SimplePredicate rule) {
        return rule.candidates == null || setting.isPlaceHatch(candidates(rule));
    }

    private static BlockInfo[] append(BlockInfo[] previous, BlockInfo[] more) {
        if (more == null || more.length == 0) return previous;
        return previous.length == 0 ? more : ArrayUtils.addAll(previous, more);
    }

    BlockInfo[] select(TraceabilityPredicate predicate, int z) {
        if (lastLayer != z) {
            lastLayer = z;
            layer.clear();
            occupied.seedLayer(z, layer);
        }
        for (SimplePredicate rule : predicate.limited) {
            if (!room(rule, z) || !allowed(rule) || rule.minLayerCount <= 0) continue;
            int count = Math.max(layer.getInt(rule), occupied.layer(rule, z));
            if (count < rule.minLayerCount) {
                layer.addTo(rule, 1);
                return candidates(rule);
            }
        }
        for (SimplePredicate rule : predicate.limited) {
            if (!room(rule, z) || !allowed(rule) || rule.minCount <= 0) continue;
            int count = Math.max(global.getInt(rule), occupied.global(rule));
            if (count < rule.minCount) {
                global.addTo(rule, 1);
                return candidates(rule);
            }
        }
        BlockInfo[] result = EMPTY;
        for (SimplePredicate rule : predicate.limited) {
            if (!room(rule, z) || !allowed(rule)) continue;
            layer.addTo(rule, 1);
            global.addTo(rule, 1);
            result = append(result, candidates(rule));
        }
        for (SimplePredicate rule : predicate.common) {
            if (predicate.common.size() > 1 && !allowed(rule)) continue;
            result = append(result, candidates(rule));
        }
        return result;
    }
}
